import { useMemo, useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Card, CardHeader, CardTitle, CardDescription, CardContent } from "../../components/common/Card";
import { Badge } from "../../components/common/Badge";
import { Button } from "../../components/common/Button";
import { Modal } from "../../components/common/Modal";
import {
  CheckSquare,
  Check,
  X,
  RefreshCw,
  AlertCircle,
  Briefcase,
  MapPin,
  Calendar,
  Eye,
  UserCheck,
  Clock,
  AlertTriangle,
  Kanban,
  ShieldCheck,
  Users,
  Layers,
  MessageSquare,
  Loader2,
  Search,
} from "lucide-react";
import { staffJobsApi } from "../../api/endpoints/staffJobs.api";
import { staffCompaniesApi } from "../../api/endpoints/staffCompanies.api";
import { internalProposalsApi } from "../../api/endpoints/internalProposals.api";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import type { JobResponse } from "../../api/endpoints/hrJobs.api";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { useNavigate } from "react-router-dom";

function formatSalary(min?: number | null, max?: number | null): string {
  if (min == null && max == null) return "Thoả thuận";
  if (min != null && max != null) {
    return `${min.toLocaleString("vi-VN")} - ${max.toLocaleString("vi-VN")} đ`;
  }
  if (min != null) return `Từ ${min.toLocaleString("vi-VN")} đ`;
  return `Lên đến ${max!.toLocaleString("vi-VN")} đ`;
}

function formatDateTime(value?: string | null): string {
  if (!value) return "—";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

type StaffJobTab = "PENDING" | "APPROVED" | "REJECTED";

export function StaffJobsPage() {
  const currentUser = useAuthStore((s) => s.user);
  const chatRole = normalizeRole(currentUser?.role) === "ADMIN" ? "ADMIN" : "STAFF";
  const queryClient = useQueryClient();
  const navigate = useNavigate();

  // Tabs trạng thái: PENDING (mặc định), APPROVED, REJECTED
  const [activeTab, setActiveTab] = useState<StaffJobTab>("PENDING");

  // Lọc theo doanh nghiệp, phạm vi, tìm kiếm & sắp xếp
  const [selectedCompanyId, setSelectedCompanyId] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [visibilityFilter, setVisibilityFilter] = useState<"ALL" | "PUBLIC" | "PRIVATE">("ALL");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "title_asc" | "deadline_asc">("newest");

  // Modal từ chối
  const [rejectingJob, setRejectingJob] = useState<JobResponse | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejectError, setRejectError] = useState("");

  // Modal trao đổi Staff ↔ HR cho JD Nội bộ (Private)
  const [chatJob, setChatJob] = useState<JobResponse | null>(null);

  const {
    data: chatProposal,
    isLoading: loadingChatProposal,
    isFetching: syncingChatProposal,
  } = useQuery({
    queryKey: ["internal-proposal-by-job", chatJob?.id],
    queryFn: async () => (await internalProposalsApi.getProposalByJob(chatJob!.id)).data ?? null,
    enabled: Boolean(chatJob?.id),
    refetchInterval: 2_500,
    refetchIntervalInBackground: false,
  });

  const sendChatMutation = useMutation({
    mutationFn: ({ jobId, content }: { jobId: string; content: string }) =>
      internalProposalsApi.postMessageByJob(jobId, content),
    onSuccess: (res, vars) => {
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-by-job", vars.jobId], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["internal-proposal-by-job", vars.jobId] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi tin nhắn trao đổi"));
      }
    },
  });

  // Query danh sách doanh nghiệp cho dropdown lọc
  const { data: companiesData } = useQuery({
    queryKey: ["staff", "companies", "dropdown"],
    queryFn: async () => {
      const res = await staffCompaniesApi.list({ page: 0, size: 100 });
      return res.data?.items || [];
    },
  });

  // Gọi API lấy danh sách tin theo status và companyId
  const {
    data: jobsResponse,
    isLoading,
    isError,
    refetch,
    isFetching,
  } = useQuery({
    queryKey: ["staff", "jobs", activeTab, selectedCompanyId],
    queryFn: async () => {
      const res = await staffJobsApi.getStaffJobs({
        status: activeTab,
        companyId: selectedCompanyId || undefined,
        page: 0,
        size: 50,
      });
      return res.data;
    },
    refetchOnWindowFocus: true,
  });

  const jobs: JobResponse[] = useMemo(() => {
    const raw = jobsResponse?.items || [];
    const q = searchQuery.trim().toLowerCase();
    const list = raw.filter((j) => {
      if (visibilityFilter === "PRIVATE" && j.visibility !== "PRIVATE") return false;
      if (visibilityFilter === "PUBLIC" && j.visibility === "PRIVATE") return false;
      if (!q) return true;
      return (
        (j.title || "").toLowerCase().includes(q) ||
        (j.companyName || "").toLowerCase().includes(q) ||
        (j.city || "").toLowerCase().includes(q) ||
        (j.position || "").toLowerCase().includes(q)
      );
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "title_asc") {
        return (a.title || "").localeCompare(b.title || "", "vi");
      }
      if (sortBy === "deadline_asc") {
        const da = a.deadline ? new Date(a.deadline).getTime() : Number.MAX_SAFE_INTEGER;
        const db = b.deadline ? new Date(b.deadline).getTime() : Number.MAX_SAFE_INTEGER;
        return da - db;
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [jobsResponse?.items, searchQuery, visibilityFilter, sortBy]);

  // Mutation phê duyệt
  const approveMutation = useMutation({
    mutationFn: (job: JobResponse) => staffJobsApi.approveJob(job.id),
    onSuccess: (_res, job) => {
      toast.success(
        job.visibility === "PRIVATE"
          ? "Đã phê duyệt JD Nội bộ và kích hoạt ghi danh học viên vào đợt IOC!"
          : "Phê duyệt tin tuyển dụng thành công!"
      );
      setRejectingJob(null);
      queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể phê duyệt tin"));
      }
    },
  });

  // Mutation từ chối
  const rejectMutation = useMutation({
    mutationFn: ({ jobId, reason }: { jobId: string; reason: string }) =>
      staffJobsApi.rejectJob(jobId, reason),
    onSuccess: () => {
      toast.success("Đã từ chối tin tuyển dụng.");
      setRejectingJob(null);
      setRejectReason("");
      queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể từ chối tin"));
      }
    },
  });

  const needsStaffPrivateSetup = (job: JobResponse) =>
    job.visibility === "PRIVATE" &&
    (!job.iocBatchId || !job.assignedMentorId || (job.enrolledCandidates?.length ?? 0) === 0);

  const handleApprove = (job: JobResponse) => {
    if (needsStaffPrivateSetup(job)) {
      navigate(`/staff/jobs/${job.id}`);
      return;
    }
    approveMutation.mutate(job);
  };

  const handleOpenReject = (job: JobResponse) => {
    setRejectingJob(job);
    setRejectReason("");
    setRejectError("");
  };

  const handleConfirmReject = () => {
    if (!rejectingJob) return;
    if (!rejectReason.trim()) {
      setRejectError("Vui lòng nhập lý do từ chối tin tuyển dụng.");
      return;
    }
    setRejectError("");
    rejectMutation.mutate({ jobId: rejectingJob.id, reason: rejectReason.trim() });
  };

  const getStatusBadge = (status: string) => {
    switch (status) {
      case "PENDING":
        return <Badge variant="warning"><span>Chờ duyệt</span></Badge>;
      case "APPROVED":
        return <Badge variant="verified"><span>Đã duyệt</span></Badge>;
      case "REJECTED":
        return <Badge variant="danger"><span>Đã trả lại</span></Badge>;
      default:
        return <Badge variant="outline"><span>{status}</span></Badge>;
    }
  };

  return (
    <div className="space-y-6 notranslate" translate="no">
      {/* Header */}
      <div className="pb-4 border-b border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground">
            <span>Kiểm Duyệt Tin Tuyển Dụng & Vận Hành</span>
          </h1>
          <p className="text-xs text-muted mt-1">
            <span>Phân hệ dành cho Cán bộ tuyển sinh & hướng nghiệp (STAFF)</span>
          </p>
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`} />}
            onClick={() => refetch()}
          >
            Làm mới
          </Button>
        </div>
      </div>

      {/* Tabs & Filter Bar (Giao diện chuẩn nhóm thống nhất) */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-surface p-3 rounded-xl border border-border">
        {/* Tabs */}
        <div className="flex items-center gap-1.5 p-1 bg-slate-100 dark:bg-slate-800 rounded-lg w-full sm:w-fit overflow-x-auto">
          <button
            type="button"
            onClick={() => setActiveTab("PENDING")}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all cursor-pointer whitespace-nowrap ${
              activeTab === "PENDING"
                ? "bg-surface text-primary shadow-xs font-semibold"
                : "text-muted hover:text-foreground"
            }`}
          >
            Chờ duyệt
          </button>
          <button
            type="button"
            onClick={() => setActiveTab("APPROVED")}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all cursor-pointer whitespace-nowrap ${
              activeTab === "APPROVED"
                ? "bg-surface text-primary shadow-xs font-semibold"
                : "text-muted hover:text-foreground"
            }`}
          >
            Đã duyệt
          </button>
          <button
            type="button"
            onClick={() => setActiveTab("REJECTED")}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-all cursor-pointer whitespace-nowrap ${
              activeTab === "REJECTED"
                ? "bg-surface text-primary shadow-xs font-semibold"
                : "text-muted hover:text-foreground"
            }`}
          >
            Đã trả lại
          </button>
        </div>

        {/* Bộ lọc theo doanh nghiệp, phạm vi, tìm kiếm & sắp xếp */}
        <div className="flex flex-wrap items-center gap-2 w-full sm:w-auto">
          <div className="relative flex-1 sm:w-56">
            <Search className="absolute left-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm tiêu đề, công ty, vị trí..."
              className="w-full pl-8 pr-3 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            id="company-filter"
            aria-label="Lọc theo doanh nghiệp"
            value={selectedCompanyId}
            onChange={(e) => setSelectedCompanyId(e.target.value)}
            className="w-full sm:w-auto px-3 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary focus:ring-1 focus:ring-primary/20 sm:min-w-[180px]"
          >
            <option value="">Tất cả doanh nghiệp</option>
            {(companiesData || []).map((comp) => (
              <option key={comp.id} value={comp.id}>
                {comp.name}
              </option>
            ))}
          </select>
          <select
            aria-label="Lọc phạm vi tin"
            value={visibilityFilter}
            onChange={(e) => setVisibilityFilter(e.target.value as typeof visibilityFilter)}
            className="px-2.5 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
          >
            <option value="ALL">Tất cả phạm vi</option>
            <option value="PUBLIC">Công khai</option>
            <option value="PRIVATE">Nội bộ (IOC)</option>
          </select>
          <select
            aria-label="Sắp xếp tin tuyển dụng"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="px-2.5 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
          >
            <option value="newest">Mới nhất</option>
            <option value="oldest">Cũ nhất</option>
            <option value="title_asc">Tiêu đề A → Z</option>
            <option value="deadline_asc">Hạn nộp gần nhất</option>
          </select>
        </div>
      </div>

      {/* Danh sách tin tuyển dụng */}
      <div className="space-y-4">
        <h2 className="text-base font-semibold text-foreground flex items-center gap-2">
          <CheckSquare className="h-5 w-5 text-warning" />
          <span>
            {activeTab === "PENDING"
              ? `Tin tuyển dụng (JD) đang chờ duyệt (${jobs.length} tin)`
              : activeTab === "APPROVED"
              ? `Tin tuyển dụng đã duyệt (${jobs.length} tin)`
              : `Tin tuyển dụng đã từ chối (${jobs.length} tin)`}
          </span>
        </h2>

        {isLoading ? (
          <div className="py-12 text-center text-sm text-muted">
            <RefreshCw className="h-5 w-5 animate-spin mx-auto mb-2 text-primary" />
            <span>Đang tải danh sách tin...</span>
          </div>
        ) : isError ? (
          <Card>
            <CardContent className="py-8 text-center space-y-3">
              <AlertCircle className="h-8 w-8 text-danger mx-auto" />
              <p className="text-sm text-danger font-medium">
                <span>Không thể tải danh sách tin tuyển dụng.</span>
              </p>
              <Button size="sm" variant="outline" onClick={() => refetch()}>
                Thử lại
              </Button>
            </CardContent>
          </Card>
        ) : jobs.length === 0 ? (
          <Card>
            <CardContent className="py-12 text-center text-sm text-muted">
              <Briefcase className="h-8 w-8 mx-auto mb-2 text-muted/50" />
              <span>
                {activeTab === "PENDING"
                  ? "Hiện không có tin tuyển dụng nào đang chờ duyệt."
                  : activeTab === "APPROVED"
                  ? "Chưa có tin tuyển dụng nào được duyệt."
                  : "Chưa có tin tuyển dụng nào bị từ chối."}
              </span>
            </CardContent>
          </Card>
        ) : (
          jobs.map((job) => {
            const requiredSkills = (job.skills || []).filter((s) => s.required);
            const preferredSkills = (job.skills || []).filter((s) => !s.required);

            return (
              <Card key={job.id} className="transition-all hover:border-primary/40">
                <CardHeader>
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <CardTitle
                          className="text-base cursor-pointer hover:text-primary transition-colors"
                          onClick={() => navigate(`/staff/jobs/${job.id}`)}
                        >
                          <span>{job.title}</span>
                        </CardTitle>
                        {job.visibility === "PRIVATE" && (
                          <span className="inline-flex items-center gap-1 rounded-full border border-indigo-200 bg-indigo-50 px-2.5 py-0.5 text-[11px] font-semibold text-indigo-700">
                            <ShieldCheck className="h-3.5 w-3.5" />
                            Nội bộ (Private • IOC)
                          </span>
                        )}
                      </div>
                      <CardDescription className="flex flex-wrap items-center gap-2 mt-1">
                        <span>Doanh nghiệp: <strong>{job.companyName || "Chưa cập nhật"}</strong></span>
                        {job.city && (
                          <span className="flex items-center gap-1">
                            • <MapPin className="h-3 w-3" /> {job.city}
                          </span>
                        )}
                        {job.deadline && (
                          <span className="flex items-center gap-1 text-muted">
                            • <Calendar className="h-3 w-3" /> Hạn: {job.deadline}
                          </span>
                        )}
                      </CardDescription>
                    </div>
                    <div>{getStatusBadge(job.status)}</div>
                  </div>
                </CardHeader>

                <CardContent className="space-y-4">
                  {/* Thông tin thực tập nội bộ IOC nếu là JD Private */}
                  {job.visibility === "PRIVATE" && (
                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 rounded-lg border border-indigo-200 bg-indigo-50/60 px-3 py-2 text-xs text-indigo-900">
                      {(job.iocBatchName || job.iocBatchId) && (
                        <span className="inline-flex items-center gap-1.5">
                          <Layers className="h-3.5 w-3.5 text-indigo-600" />
                          Đợt IOC: <strong>{job.iocBatchId}{job.iocBatchName && job.iocBatchName !== job.iocBatchId ? ` — ${job.iocBatchName}` : ""}</strong>
                        </span>
                      )}
                      {(job.assignedMentorName || job.assignedMentorEmail) && (
                        <span className="inline-flex items-center gap-1.5">
                          <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                          Mentor: <strong>{job.assignedMentorName || job.assignedMentorEmail}</strong>
                        </span>
                      )}
                      <span className="inline-flex items-center gap-1.5">
                        <Users className="h-3.5 w-3.5 text-indigo-600" />
                        Ứng viên ghi danh: <strong>{job.enrolledCandidates?.length ?? 0} học viên</strong>
                      </span>
                    </div>
                  )}
                  {/* Lý do từ chối nếu ở tab REJECTED hoặc tin có lý do từ chối */}
                  {(activeTab === "REJECTED" || job.status === "REJECTED") && job.rejectedReason && (
                    <div className="flex items-start gap-2 p-3 rounded-lg bg-danger-light border border-danger/20 text-xs text-danger">
                      <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" />
                      <div>
                        <span className="font-semibold">Lý do trả lại: </span>
                        <span>{job.rejectedReason}</span>
                      </div>
                    </div>
                  )}

                  <div className="text-xs text-muted leading-relaxed space-y-1.5">
                    <p>
                      Mức lương:{" "}
                      <strong>
                        {formatSalary(
                          job.salaryMin != null ? Number(job.salaryMin) : null,
                          job.salaryMax != null ? Number(job.salaryMax) : null
                        )}
                      </strong>
                      {job.quantity && (
                        <span> • Số lượng: <strong>{job.quantity} người</strong></span>
                      )}
                      {job.level && (
                        <span> • Cấp bậc: <strong>{job.level}</strong></span>
                      )}
                      {job.workMode && (
                        <span> • Chế độ: <strong>{job.workMode}</strong></span>
                      )}
                    </p>

                    {requiredSkills.length > 0 && (
                      <div className="flex flex-wrap items-center gap-1.5 pt-1">
                        <span className="font-semibold text-foreground">Kỹ năng bắt buộc:</span>
                        {requiredSkills.map((s) => (
                          <Badge key={s.skillId} variant="primary" size="sm">
                            <span>{s.skillName || s.skillCode} (≥{s.minScore}đ)</span>
                          </Badge>
                        ))}
                      </div>
                    )}

                    {preferredSkills.length > 0 && (
                      <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                        <span className="font-medium text-muted">Kỹ năng ưu tiên:</span>
                        {preferredSkills.map((s) => (
                          <Badge key={s.skillId} variant="outline" size="sm">
                            <span>{s.skillName || s.skillCode} (≥{s.minScore}đ)</span>
                          </Badge>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Footer của card: Người duyệt & thời điểm bên trái 1 dòng, nút hành động bên phải */}
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-3 border-t border-border-subtle">
                    {activeTab !== "PENDING" || job.status !== "PENDING" || job.reviewedBy ? (
                      <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted">
                        {job.reviewedBy && (
                          <span className="flex items-center gap-1.5 text-foreground font-medium">
                            <UserCheck className="h-3.5 w-3.5 text-primary" />
                            <span>Người kiểm duyệt: <strong>{job.reviewedBy}</strong></span>
                          </span>
                        )}
                        {job.reviewedAt && (
                          <>
                            {job.reviewedBy && <span className="text-muted/60 hidden sm:inline">•</span>}
                            <span className="flex items-center gap-1.5">
                              <Clock className="h-3.5 w-3.5" />
                              <span>Thời gian duyệt: {formatDateTime(job.reviewedAt)}</span>
                            </span>
                          </>
                        )}
                      </div>
                    ) : (
                      <div />
                    )}

                    <div className="flex flex-wrap items-center gap-2 shrink-0">
                      {job.visibility === "PRIVATE" && (
                        <Button
                          variant="secondary"
                          size="sm"
                          leftIcon={<MessageSquare className="h-4 w-4" />}
                          onClick={() => setChatJob(job)}
                        >
                          Trao đổi với HR
                        </Button>
                      )}
                      <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<Kanban className="h-4 w-4" />}
                        onClick={() => navigate(`/staff/jobs/${job.id}/board`)}
                      >
                        Bảng Kanban
                      </Button>

                      <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<Eye className="h-4 w-4" />}
                        onClick={() => navigate(`/staff/jobs/${job.id}`)}
                      >
                        Xem chi tiết
                      </Button>

                      {job.status === "PENDING" && (
                        <>
                          <Button
                            variant="outline"
                            size="sm"
                            className="text-danger border-rose-200 hover:bg-rose-50"
                            leftIcon={<X className="h-4 w-4" />}
                            disabled={approveMutation.isPending || rejectMutation.isPending}
                            onClick={() => handleOpenReject(job)}
                          >
                            Từ chối (kèm lý do)
                          </Button>
                          <Button
                            variant="primary"
                            size="sm"
                            leftIcon={<Check className="h-4 w-4" />}
                            disabled={approveMutation.isPending || rejectMutation.isPending}
                            onClick={() => handleApprove(job)}
                          >
                            {approveMutation.isPending
                              ? "Đang xử lý..."
                              : needsStaffPrivateSetup(job)
                                ? "Thiết lập & Duyệt JD"
                                : "Phê duyệt tin JD"}
                          </Button>
                        </>
                      )}
                    </div>
                  </div>
                </CardContent>
              </Card>
            );
          })
        )}
      </div>

      {/* Modal trao đổi trực tiếp Staff ↔ HR cho JD Nội bộ */}
      <Modal
        isOpen={Boolean(chatJob)}
        onClose={() => setChatJob(null)}
        title={chatJob ? `Trao đổi với HR — ${chatJob.title}` : "Trao đổi với HR"}
        size="lg"
      >
        {chatJob && (
          <div className="space-y-4 max-h-[75vh] overflow-y-auto pr-1">
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 rounded-xl bg-indigo-50/70 border border-indigo-200 p-3.5 text-xs">
              <div>
                <span className="text-indigo-700 font-medium">Doanh nghiệp:</span>
                <p className="font-bold text-slate-900 mt-0.5">{chatJob.companyName || "Chưa cập nhật"}</p>
              </div>
              <div>
                <span className="text-indigo-700 font-medium">Đợt IOC &amp; Mentor:</span>
                <p className="font-bold text-slate-900 mt-0.5">
                  {chatJob.iocBatchId || "—"} • {chatJob.assignedMentorName || chatJob.assignedMentorEmail || "Chưa gán"}
                </p>
              </div>
              <div>
                <span className="text-indigo-700 font-medium">Học viên ghi danh:</span>
                <p className="font-bold text-slate-900 mt-0.5">
                  {chatJob.enrolledCandidates?.length ?? 0} học viên
                </p>
              </div>
            </div>

            {loadingChatProposal ? (
              <div className="py-10 flex items-center justify-center gap-2 text-xs text-muted">
                <Loader2 className="h-4 w-4 animate-spin" /> Đang tải lịch sử trao đổi với HR...
              </div>
            ) : (
              <ProposalChatPanel
                messages={chatProposal?.messages ?? []}
                participants={chatProposal?.participants}
                currentRole={chatRole}
                currentUserId={currentUser?.id}
                title="Trao đổi Staff ↔ HR & Mentor"
                canSend={
                  chatProposal?.status !== "REJECTED" &&
                  chatProposal?.status !== "CANCELLED" &&
                  chatJob.status !== "CLOSED"
                }
                isSending={sendChatMutation.isPending}
                isLiveSyncing={syncingChatProposal}
                placeholder="Nhắn tin cho HR về thông tin JD (lương, phúc lợi, yêu cầu, ứng viên)... Nhấn Enter để gửi"
                onSend={(content) => sendChatMutation.mutate({ jobId: chatJob.id, content })}
              />
            )}

            <div className="flex items-center justify-between gap-2 pt-2 border-t border-border">
              <Button
                variant="outline"
                size="sm"
                leftIcon={<Eye className="h-4 w-4" />}
                onClick={() => {
                  const targetId = chatJob.id;
                  setChatJob(null);
                  navigate(`/staff/jobs/${targetId}`);
                }}
              >
                Mở trang chi tiết JD
              </Button>
              {chatJob.status === "PENDING" && (
                <div className="flex items-center gap-2">
                  <Button
                    variant="outline"
                    size="sm"
                    className="text-danger border-rose-200 hover:bg-rose-50"
                    leftIcon={<X className="h-4 w-4" />}
                    onClick={() => {
                      const target = chatJob;
                      setChatJob(null);
                      handleOpenReject(target);
                    }}
                  >
                    Từ chối
                  </Button>
                  <Button
                    variant="primary"
                    size="sm"
                    leftIcon={<Check className="h-4 w-4" />}
                    disabled={approveMutation.isPending}
                    onClick={() => {
                      const target = chatJob;
                      setChatJob(null);
                      handleApprove(target);
                    }}
                  >
                    {needsStaffPrivateSetup(chatJob) ? "Thiết lập & Duyệt JD" : "Phê duyệt tin JD"}
                  </Button>
                </div>
              )}
            </div>
          </div>
        )}
      </Modal>

      {/* Modal từ chối kèm lý do */}
      <Modal
        isOpen={Boolean(rejectingJob)}
        onClose={() => {
          if (!rejectMutation.isPending) {
            setRejectingJob(null);
            setRejectReason("");
            setRejectError("");
          }
        }}
        closeOnOverlayClick={!rejectMutation.isPending}
        title="Từ chối tin tuyển dụng"
        description={`Nhập lý do từ chối cho tin: "${rejectingJob?.title}"`}
        footer={
          <div className="flex items-center justify-end gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={rejectMutation.isPending}
              onClick={() => {
                setRejectingJob(null);
                setRejectReason("");
                setRejectError("");
              }}
            >
              Hủy
            </Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={rejectMutation.isPending}
              disabled={rejectMutation.isPending}
              onClick={handleConfirmReject}
            >
              {rejectMutation.isPending ? "Đang gửi..." : "Xác nhận từ chối"}
            </Button>
          </div>
        }
      >
        <div className="space-y-3">
          <label className="block text-xs font-semibold text-foreground">
            Lý do từ chối <span className="text-danger">*</span>
          </label>
          <textarea
            maxLength={1000}
            aria-invalid={rejectError ? true : undefined}
            className={`w-full p-2.5 text-xs rounded-lg border bg-surface text-foreground outline-none focus:ring-1 resize-none h-24 ${
              rejectError
                ? "border-danger focus:border-danger focus:ring-danger/20"
                : "border-border focus:border-danger focus:ring-danger/20"
            }`}
            placeholder="Ví dụ: Mô tả công việc chưa rõ ràng, mức lương chưa phù hợp với cấp bậc..."
            value={rejectReason}
            onChange={(e) => {
              setRejectReason(e.target.value);
              if (rejectError) setRejectError("");
            }}
          />
          {rejectError && (
            <p className="text-xs font-medium text-danger" role="alert">
              {rejectError}
            </p>
          )}
          <p className="text-right text-[11px] text-muted">{rejectReason.length}/1000</p>
        </div>
      </Modal>
    </div>
  );
}