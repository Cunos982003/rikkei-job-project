import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Plus,
  Send,
  Building2,
  Users,
  Layers,
  MessageSquare,
  CheckCircle2,
  XCircle,
  Clock,
  Search,
  X,
  Loader2,
  ExternalLink,
  RefreshCw,
  CalendarDays,
} from "lucide-react";
import { toast } from "sonner";
import {
  internalProposalsApi,
  type CandidateEligibilityDto,
  type CandidateLookupDto,
  type ProposalResponse,
  type ProposalStatus,
} from "../../api/endpoints/internalProposals.api";
import { calcInclusiveWeeks } from "../../api/endpoints/internComplaints.api";
import { evaluationApi } from "../../api/endpoints/evaluation.api";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import { useAuthStore } from "../../store/useAuthStore";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

const STATUS_META: Record<
  ProposalStatus,
  { label: string; className: string }
> = {
  PENDING: {
    label: "Chờ HR phản hồi",
    className: "bg-amber-50 text-amber-800 border-amber-200",
  },
  IN_DISCUSSION: {
    label: "Đang trao đổi",
    className: "bg-blue-50 text-blue-700 border-blue-200",
  },
  ACCEPTED: {
    label: "Đã tạo JD Nội bộ",
    className: "bg-emerald-50 text-emerald-700 border-emerald-200",
  },
  REJECTED: {
    label: "HR từ chối",
    className: "bg-rose-50 text-rose-700 border-rose-200",
  },
  CANCELLED: {
    label: "Đã hủy",
    className: "bg-slate-100 text-muted border-border",
  },
};

function getMentorLiveStatusMeta(p: ProposalResponse): { label: string; className: string } {
  if (p.createdJobId) {
    switch (p.createdJobStatus) {
      case "APPROVED":
        return {
          label: "Đã được Staff phê duyệt",
          className: "bg-emerald-50 text-emerald-700 border-emerald-200",
        };
      case "PENDING":
        return {
          label: "JD Nội bộ chờ Staff duyệt",
          className: "bg-amber-50 text-amber-800 border-amber-200",
        };
      case "REJECTED":
        return {
          label: "JD bị Staff trả lại",
          className: "bg-rose-50 text-rose-700 border-rose-200",
        };
      case "CLOSED":
        return {
          label: "JD Nội bộ đã đóng",
          className: "bg-slate-100 text-foreground/90 border-border",
        };
      default:
        break;
    }
  }
  return STATUS_META[p.status] ?? STATUS_META.PENDING;
}

export function MentorInternalProposalsPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const currentUser = useAuthStore((s) => s.user);

  const initialCandidateId = searchParams.get("candidateId") || "";

  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [isCreateOpen, setIsCreateOpen] = useState(Boolean(initialCandidateId));
  const [selectedProposalId, setSelectedProposalId] = useState<string | null>(null);
  const lastSeenMsgCountRef = useRef<number>(0);

  // Create form state
  const [companyId, setCompanyId] = useState("");
  const [title, setTitle] = useState("");
  const [position, setPosition] = useState("");
  const [iocBatchId, setIocBatchId] = useState("IOC-2026-B1");
  const [iocBatchName, setIocBatchName] = useState("Đợt thực tập IOC Mùa Thu 2026");
  const [groupName, setGroupName] = useState("");
  const [topicName, setTopicName] = useState("");
  const [message, setMessage] = useState("");
  const [candKeyword, setCandKeyword] = useState("");
  const [listSearch, setListSearch] = useState("");
  const [listSort, setListSort] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [selectedCandidates, setSelectedCandidates] = useState<CandidateLookupDto[]>([]);
  const [page, setPage] = useState(0);

  const { data: proposalPage, isLoading, isFetching, refetch } = useQuery({
    queryKey: ["mentor-internal-proposals", statusFilter, page],
    queryFn: async () => {
      const res = await internalProposalsApi.listMentorProposals(statusFilter, page, 20);
      const data = res.data ?? null;
      for (const item of data?.items ?? []) {
        queryClient.setQueryData(["internal-proposal-detail", item.id], item);
      }
      return data;
    },
    refetchInterval: 5_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });
  const rawProposals = useMemo(() => proposalPage?.items ?? [], [proposalPage?.items]);
  const proposals = useMemo(() => {
    const q = listSearch.trim().toLowerCase();
    const list = q
      ? rawProposals.filter((p) =>
          [p.title, p.companyName, p.iocBatchId, p.position, p.jdDraft?.title]
            .filter(Boolean)
            .join(" ")
            .toLowerCase()
            .includes(q)
        )
      : [...rawProposals];
    list.sort((a, b) => {
      if (listSort === "oldest") {
        return new Date(a.updatedAt || a.createdAt || 0).getTime() - new Date(b.updatedAt || b.createdAt || 0).getTime();
      }
      if (listSort === "title_asc") {
        return (a.jdDraft?.title || a.title || "").localeCompare(b.jdDraft?.title || b.title || "", "vi");
      }
      return new Date(b.updatedAt || b.createdAt || 0).getTime() - new Date(a.updatedAt || a.createdAt || 0).getTime();
    });
    return list;
  }, [rawProposals, listSearch, listSort]);
  const pagination = proposalPage?.pagination;

  const { data: liveProposalDetail, isFetching: isLiveChatFetching } = useQuery({
    queryKey: ["internal-proposal-detail", selectedProposalId],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(selectedProposalId!)).data ?? null,
    enabled: Boolean(selectedProposalId),
    staleTime: 0,
    refetchOnMount: "always",
    refetchInterval: 2_500,
    refetchIntervalInBackground: false,
  });

  const selectedProposal: ProposalResponse | null =
    liveProposalDetail ?? (selectedProposalId ? proposals.find((p) => p.id === selectedProposalId) ?? null : null);

  useEffect(() => {
    const count = selectedProposal?.messages?.length ?? 0;
    if (selectedProposalId && count > lastSeenMsgCountRef.current && lastSeenMsgCountRef.current > 0) {
      queryClient.invalidateQueries({ queryKey: ["mentor-internal-proposals"] });
    }
    lastSeenMsgCountRef.current = count;
  }, [selectedProposal?.messages?.length, selectedProposalId, queryClient]);

  const { data: companies = [] } = useQuery({
    queryKey: ["internal-proposal-companies"],
    queryFn: async () => (await internalProposalsApi.listActiveCompanies()).data ?? [],
    enabled: isCreateOpen,
  });

  const { data: batches = [] } = useQuery({
    queryKey: ["internal-proposal-batches"],
    queryFn: async () => (await internalProposalsApi.listIocBatches()).data ?? [],
    enabled: isCreateOpen,
  });

  const selectedBatch = useMemo(
    () => batches.find((b) => b.id === iocBatchId) ?? batches[0] ?? null,
    [batches, iocBatchId]
  );

  const effectiveBatchId = selectedBatch?.id || iocBatchId;
  const effectiveBatchName = selectedBatch?.name || iocBatchName || effectiveBatchId;
  const autoDurationWeeks = useMemo(() => {
    if (selectedBatch?.durationWeeks) return selectedBatch.durationWeeks;
    const computed = calcInclusiveWeeks(selectedBatch?.startDate, selectedBatch?.endDate);
    return computed ?? 12;
  }, [selectedBatch]);

  const { data: assignedCandidates = [] } = useQuery({
    queryKey: ["mentor-assigned-candidates-for-proposal"],
    queryFn: () => evaluationApi.getAssignedCandidates(),
    enabled: isCreateOpen,
  });

  const { data: eligibilityList = [], isFetching: searchingCandidates } = useQuery({
    queryKey: ["internal-proposal-candidate-eligibility", effectiveBatchId, candKeyword],
    queryFn: async () =>
      (await internalProposalsApi.listCandidateEligibility({ batchId: effectiveBatchId, keyword: candKeyword })).data ?? [],
    enabled: isCreateOpen,
  });

  const candidateOptions = useMemo<CandidateEligibilityDto[]>(() => {
    const byKey = new Map<string, CandidateEligibilityDto>();
    for (const c of eligibilityList) {
      const key = c.email?.trim().toLowerCase() || c.userId;
      if (!byKey.has(key)) byKey.set(key, c);
    }
    for (const ac of assignedCandidates) {
      const key = ac.email?.trim().toLowerCase() || ac.userId;
      if (!byKey.has(key)) {
        byKey.set(key, {
          userId: ac.userId,
          fullName: ac.fullName,
          email: ac.email,
          classCode: ac.classCode,
          eligible: true,
          alreadyActiveInBatch: false,
          batchSuspended: false,
          globalRevoked: false,
          ineligibleReason: null,
        });
      }
    }
    const list = Array.from(byKey.values());
    if (!candKeyword.trim()) return list.slice(0, 30);
    const q = candKeyword.trim().toLowerCase();
    return list
      .filter(
        (c) =>
          (c.fullName && c.fullName.toLowerCase().includes(q)) ||
          (c.email && c.email.toLowerCase().includes(q))
      )
      .slice(0, 30);
  }, [assignedCandidates, eligibilityList, candKeyword]);

  const effectiveSelectedCandidates = useMemo(() => {
    if (selectedCandidates.length > 0 || !initialCandidateId) return selectedCandidates;
    const pre = candidateOptions.find(
      (c) => c.userId === initialCandidateId && c.eligible && !c.hasActiveInternship
    );
    return pre ? [pre] : selectedCandidates;
  }, [selectedCandidates, initialCandidateId, candidateOptions]);

  // Tự động lọc bỏ ứng viên đang tham gia thực tập hoặc không đủ điều kiện, chỉ hiển thị ứng viên khả dụng
  const { availableCandidateOptions, hiddenIneligibleCount } = useMemo(() => {
    const selectedIds = new Set(effectiveSelectedCandidates.map((x) => x.userId));
    const available: CandidateEligibilityDto[] = [];
    let hidden = 0;
    for (const cand of candidateOptions) {
      const isAvailable = cand.eligible && !cand.hasActiveInternship;
      if (isAvailable || selectedIds.has(cand.userId)) {
        available.push(cand);
      } else {
        hidden += 1;
      }
    }
    return { availableCandidateOptions: available, hiddenIneligibleCount: hidden };
  }, [candidateOptions, effectiveSelectedCandidates]);

  const toggleCandidate = (cand: CandidateLookupDto) => {
    const base = effectiveSelectedCandidates;
    const exists = base.some((c) => c.userId === cand.userId);
    if (exists) {
      setSelectedCandidates(base.filter((c) => c.userId !== cand.userId));
    } else {
      setSelectedCandidates([...base, cand]);
    }
  };

  const createMutation = useMutation({
    mutationFn: () =>
      internalProposalsApi.createProposal({
        companyId,
        title: title.trim(),
        position: position.trim(),
        iocBatchId: effectiveBatchId.trim(),
        iocBatchName: effectiveBatchName.trim() || effectiveBatchId.trim(),
        groupName: groupName.trim() || undefined,
        topicName: topicName.trim() || title.trim(),
        durationWeeks: autoDurationWeeks,
        startDate: selectedBatch?.startDate || undefined,
        endDate: selectedBatch?.endDate || undefined,
        message: message.trim() || undefined,
        candidates: effectiveSelectedCandidates.map((c) => ({
          userId: c.userId,
          candidateEmail: c.email || undefined,
          candidateName: c.fullName || undefined,
        })),
      }),
    onSuccess: () => {
      toast.success("Đã gửi đề xuất thực tập nội bộ tới HR thành công");
      setIsCreateOpen(false);
      setTitle("");
      setPosition("");
      setGroupName("");
      setTopicName("");
      setMessage("");
      setSelectedCandidates([]);
      queryClient.invalidateQueries({ queryKey: ["mentor-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi đề xuất, vui lòng kiểm tra lại thông tin"));
      }
    },
  });

  const replyMutation = useMutation({
    mutationFn: ({ id, content }: { id: string; content: string }) =>
      internalProposalsApi.postMessage(id, content),
    onSuccess: (res) => {
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["mentor-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không gửi được tin nhắn trao đổi"));
      }
    },
  });

  const handleSubmitCreate = () => {
    if (!companyId) {
      toast.error("Vui lòng chọn doanh nghiệp tiếp nhận");
      return;
    }
    if (!title.trim() || !position.trim() || !iocBatchId.trim()) {
      toast.error("Vui lòng nhập đầy đủ tiêu đề, vị trí và đợt thực tập IOC");
      return;
    }
    if (effectiveSelectedCandidates.length === 0) {
      toast.error("Vui lòng chọn ít nhất 1 ứng viên tham gia");
      return;
    }
    createMutation.mutate();
  };

  return (
    <div className="w-full space-y-4">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground">Đề Xuất Thực Tập Nội Bộ (JD Private)</h1>
          <p className="mt-0.5 text-xs text-muted">
            Trao đổi với HR doanh nghiệp và gửi danh sách ứng viên tham gia đợt thực tập nội bộ IOC để HR khởi tạo JD Private.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => void refetch()}
            leftIcon={<RefreshCw className={cn("h-4 w-4", isFetching && "animate-spin")} />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            leftIcon={<Plus className="h-4 w-4" />}
            onClick={() => setIsCreateOpen(true)}
          >
            Gửi đề xuất cho HR
          </Button>
        </div>
      </div>

      {/* Filter pills + Search & Sort */}
      <div className="space-y-2.5">
        <div className="flex flex-wrap items-center gap-2">
          {[
            { value: "ALL", label: "Tất cả" },
            { value: "PENDING", label: "Chờ HR phản hồi" },
            { value: "IN_DISCUSSION", label: "Đang trao đổi" },
            { value: "ACCEPTED", label: "Đã tạo JD Nội bộ" },
            { value: "REJECTED", label: "Bị từ chối" },
          ].map((tab) => (
            <button
              key={tab.value}
              type="button"
              onClick={() => {
                setStatusFilter(tab.value);
                setPage(0);
              }}
              className={cn(
                "px-3.5 py-1.5 rounded-lg text-xs font-semibold border transition-all cursor-pointer",
                statusFilter === tab.value
                  ? "bg-primary text-white border-primary"
                  : "bg-surface text-muted border-border hover:bg-background/60"
              )}
            >
              {tab.label}
            </button>
          ))}
        </div>
        <div className="flex flex-col sm:flex-row gap-2">
          <div className="relative flex-1">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
            <input
              type="text"
              value={listSearch}
              onChange={(e) => setListSearch(e.target.value)}
              placeholder="Tìm theo tiêu đề, doanh nghiệp, đợt IOC, vị trí..."
              className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Sắp xếp đề xuất thực tập nội bộ"
            value={listSort}
            onChange={(e) => setListSort(e.target.value as typeof listSort)}
            className="rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary sm:w-44"
          >
            <option value="newest">Cập nhật mới nhất</option>
            <option value="oldest">Cũ nhất</option>
            <option value="title_asc">Tiêu đề A → Z</option>
          </select>
        </div>
      </div>

      {isLoading ? (
        <Card>
          <CardContent className="py-12 text-center text-sm text-muted flex items-center justify-center gap-2">
            <Loader2 className="h-4 w-4 animate-spin" /> Đang tải danh sách đề xuất...
          </CardContent>
        </Card>
      ) : proposals.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-3">
            <Layers className="h-10 w-10 text-slate-300 mx-auto" />
            <p className="font-semibold text-foreground">Chưa có đề xuất thực tập nội bộ nào</p>
            <p className="text-sm text-muted max-w-md mx-auto">
              Hãy tạo đề xuất gửi HR kèm danh sách ứng viên và đợt IOC để HR mở JD Private và gán bạn làm Mentor phụ trách.
            </p>
            <Button variant="primary" leftIcon={<Plus className="h-4 w-4" />} onClick={() => setIsCreateOpen(true)}>
              Tạo đề xuất đầu tiên
            </Button>
          </CardContent>
        </Card>
      ) : (
        <div className="grid grid-cols-1 gap-4">
          {proposals.map((p) => {
            const meta = getMentorLiveStatusMeta(p);
            const isApprovedJob =
              p.createdJobStatus === "APPROVED" || (!p.createdJobStatus && p.status === "ACCEPTED");
            return (
              <Card key={p.id} className="hover:border-primary/40 transition-colors">
                <CardContent className="p-5 flex flex-col md:flex-row md:items-center justify-between gap-4">
                  <div className="space-y-2 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-foreground">{p.title}</h3>
                      <span className={cn("px-2.5 py-0.5 rounded-full text-xs font-semibold border", meta.className)}>
                        {meta.label}
                      </span>
                      <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-indigo-50 text-indigo-700 border border-indigo-200">
                        {p.iocBatchId}
                      </span>
                    </div>
                    <div className="flex flex-wrap items-center gap-4 text-xs text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <Building2 className="h-3.5 w-3.5 text-slate-400" />
                        <strong className="text-foreground">{p.companyName}</strong>
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Users className="h-3.5 w-3.5 text-slate-400" />
                        {p.candidates.length} ứng viên đang tham gia
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <MessageSquare className="h-3.5 w-3.5 text-slate-400" />
                        {p.messages.length} trao đổi
                      </span>
                      <span className="inline-flex items-center gap-1.5 text-slate-400">
                        <Clock className="h-3.5 w-3.5" />
                        {new Date(p.createdAt).toLocaleDateString("vi-VN")}
                      </span>
                    </div>
                    <div className="flex flex-wrap gap-1.5 pt-1">
                      {p.candidates.slice(0, 6).map((c) => (
                        <span
                          key={c.userId}
                          className="inline-flex items-center px-2 py-0.5 rounded-md bg-slate-100 text-foreground/90 text-xs font-medium"
                        >
                          {c.candidateName || c.candidateEmail || c.userId.slice(0, 8)}
                        </span>
                      ))}
                      {p.candidates.length > 6 && (
                        <span className="text-xs text-muted">+{p.candidates.length - 6} khác</span>
                      )}
                    </div>
                    {p.createdJobStatus === "REJECTED" && p.createdJobRejectedReason && (
                      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
                        <strong>Lý do Staff trả lại JD:</strong> {p.createdJobRejectedReason}
                      </div>
                    )}
                    {p.status === "REJECTED" && p.hrNote && (
                      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
                        <strong>Lý do HR từ chối:</strong> {p.hrNote}
                      </div>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    {isApprovedJob && p.createdJobId && (
                      <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                        onClick={() => navigate(`/mentor/evaluations/create?jobId=${p.createdJobId}`)}
                      >
                        Chấm kỹ năng JD
                      </Button>
                    )}
                    {!isApprovedJob && p.createdJobId && p.createdJobStatus === "PENDING" && (
                      <span className="px-2.5 py-1 rounded-full text-xs font-semibold bg-amber-50 text-amber-800 border border-amber-200">
                        JD chờ Staff duyệt
                      </span>
                    )}
                    <Button
                      variant="secondary"
                      size="sm"
                      leftIcon={<MessageSquare className="h-3.5 w-3.5" />}
                      onClick={() => {
                        lastSeenMsgCountRef.current = p.messages.length;
                        setSelectedProposalId(p.id);
                      }}
                    >
                      Chi tiết & Trao đổi
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {!isLoading && pagination && ((pagination.totalPages ?? 1) > 1 || page > 0) && (
        <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-border">
          <p className="text-xs text-muted">
            Trang {(pagination.page ?? page) + 1} / {Math.max(1, pagination.totalPages ?? 1)} • Tổng{" "}
            {pagination.totalElements ?? proposals.length} đề xuất
          </p>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={page <= 0 || isFetching}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Trang trước
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={pagination.hasNext === false || (page + 1) >= (pagination.totalPages ?? 1) || isFetching}
              onClick={() => setPage((p) => p + 1)}
            >
              Trang sau
            </Button>
          </div>
        </div>
      )}

      {/* Create Proposal Modal */}
      <Modal
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        title="Gửi đề xuất thực tập nội bộ cho HR"
        size="lg"
      >
        <div className="space-y-4 max-h-[75vh] overflow-y-auto pr-1">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <label className="block text-sm font-medium text-foreground">
                Doanh nghiệp / HR tiếp nhận <span className="text-danger">*</span>
              </label>
              <select
                value={companyId}
                onChange={(e) => setCompanyId(e.target.value)}
                className="w-full h-10 px-3 text-sm rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
              >
                <option value="">-- Chọn doanh nghiệp --</option>
                {companies.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1.5">
              <label className="block text-sm font-medium text-foreground">
                Đợt thực tập IOC <span className="text-danger">*</span>
              </label>
              <select
                value={effectiveBatchId}
                onChange={(e) => {
                  const val = e.target.value;
                  setIocBatchId(val);
                  const found = batches.find((b) => b.id === val);
                  setIocBatchName(found ? found.name : val);
                }}
                className="w-full h-10 px-3 text-sm rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
              >
                {batches.length === 0 ? (
                  <>
                    <option value="IOC-2026-B1">IOC-2026-B1 — Đợt thực tập IOC Mùa Thu 2026 (12 tuần)</option>
                    <option value="IOC-2026-B2">IOC-2026-B2 — Đợt thực tập IOC Mùa Đông 2026 (12 tuần)</option>
                  </>
                ) : (
                  batches.map((b) => {
                    const wks = b.durationWeeks ?? calcInclusiveWeeks(b.startDate, b.endDate);
                    const datePart =
                      b.startDate && b.endDate
                        ? ` (${new Date(b.startDate).toLocaleDateString("vi-VN")} – ${new Date(b.endDate).toLocaleDateString("vi-VN")}${wks ? ` • ${wks} tuần` : ""})`
                        : wks
                          ? ` (${wks} tuần)`
                          : "";
                    return (
                      <option key={b.id} value={b.id}>
                        {b.id} — {b.name}
                        {datePart}
                      </option>
                    );
                  })
                )}
              </select>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <Input
              label="Tiêu đề JD nội bộ đề xuất"
              required
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="VD: Thực tập sinh Java Backend — Nhóm Banking Gateway"
            />
            <Input
              label="Vị trí thực tập"
              required
              value={position}
              onChange={(e) => setPosition(e.target.value)}
              placeholder="VD: Java Backend Intern"
            />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <Input
              label="Tên nhóm thực tập"
              value={groupName}
              onChange={(e) => setGroupName(e.target.value)}
              placeholder="VD: Nhóm 01 - Banking"
            />
            <Input
              label="Đề tài thực tập IOC"
              value={topicName}
              onChange={(e) => setTopicName(e.target.value)}
              placeholder="VD: Cổng thanh toán tài chính"
            />
            <div className="space-y-1.5">
              <label className="block text-sm font-medium text-foreground">
                Thời lượng tự động (theo đợt IOC)
              </label>
              <div className="h-10 px-3 rounded-lg border border-indigo-200 bg-indigo-50/70 flex items-center justify-between text-xs">
                <span className="inline-flex items-center gap-1.5 font-bold text-indigo-800">
                  <CalendarDays className="h-3.5 w-3.5 text-indigo-600" />
                  {autoDurationWeeks} tuần
                </span>
                {selectedBatch?.startDate && selectedBatch?.endDate && (
                  <span className="text-[11px] text-indigo-600">
                    {new Date(selectedBatch.startDate).toLocaleDateString("vi-VN")} →{" "}
                    {new Date(selectedBatch.endDate).toLocaleDateString("vi-VN")}
                  </span>
                )}
              </div>
            </div>
          </div>

          {/* Candidate Multi-select */}
          <div className="space-y-2 rounded-xl border border-border bg-background/60 p-3.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <label className="text-sm font-semibold text-foreground">
                Danh sách ứng viên tham gia <span className="text-danger">*</span> ({effectiveSelectedCandidates.length})
              </label>
              <div className="flex items-center gap-2">
                {hiddenIneligibleCount > 0 && (
                  <span className="text-[11px] font-medium text-indigo-700 bg-indigo-50 border border-indigo-200 rounded-full px-2 py-0.5">
                    Đã tự động ẩn {hiddenIneligibleCount} ứng viên đang thực tập
                  </span>
                )}
                {searchingCandidates && <Loader2 className="h-3.5 w-3.5 animate-spin text-slate-400" />}
              </div>
            </div>

            {effectiveSelectedCandidates.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {effectiveSelectedCandidates.map((c) => (
                  <span
                    key={c.userId}
                    className="inline-flex items-center gap-1 rounded-full bg-primary/10 border border-primary/25 px-2.5 py-1 text-xs font-semibold text-primary"
                  >
                    {c.fullName || c.email}
                    <button
                      type="button"
                      onClick={() => toggleCandidate(c)}
                      className="hover:text-rose-600 cursor-pointer"
                    >
                      <X className="h-3 w-3" />
                    </button>
                  </span>
                ))}
              </div>
            )}

            <div className="relative">
              <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={candKeyword}
                onChange={(e) => setCandKeyword(e.target.value)}
                placeholder="Tìm ứng viên theo tên hoặc email..."
                className="w-full h-9 pl-9 pr-3 text-sm rounded-lg border border-border bg-surface outline-none focus:border-primary"
              />
            </div>

            <div className="max-h-40 overflow-y-auto divide-y divide-slate-100 rounded-lg border border-border bg-surface">
              {availableCandidateOptions.length === 0 ? (
                <p className="p-3 text-xs text-muted text-center">
                  {candKeyword.trim()
                    ? "Không tìm thấy ứng viên chưa tham gia thực tập khớp với từ khóa"
                    : hiddenIneligibleCount > 0
                      ? "Tất cả ứng viên hiện đã tham gia thực tập hoặc đang bị hạn chế"
                      : "Không tìm thấy ứng viên phù hợp"}
                </p>
              ) : (
                availableCandidateOptions.map((c) => {
                  const checked = effectiveSelectedCandidates.some((x) => x.userId === c.userId);
                  const hasActive = Boolean(c.hasActiveInternship);
                  const disabled = (!c.eligible || hasActive) && !checked;
                  return (
                    <label
                      key={c.userId}
                      className={cn(
                        "flex items-center justify-between px-3 py-2 text-xs gap-2",
                        disabled ? "bg-background/60 opacity-65 cursor-not-allowed" : "hover:bg-background/60 cursor-pointer"
                      )}
                      title={c.ineligibleReason || undefined}
                    >
                      <div className="flex items-center gap-2.5 min-w-0">
                        <input
                          type="checkbox"
                          checked={checked}
                          disabled={disabled}
                          onChange={() => !disabled && toggleCandidate(c)}
                          className="rounded border-border text-primary focus:ring-primary disabled:opacity-50"
                        />
                        <div className="truncate">
                          <span className="font-semibold text-foreground">{c.fullName || c.email}</span>
                          {c.email && <span className="text-muted ml-2">{c.email}</span>}
                          {!c.eligible && c.ineligibleReason && (
                            <p className="text-[11px] text-rose-600 mt-0.5 truncate">{c.ineligibleReason}</p>
                          )}
                        </div>
                      </div>
                      <div className="flex items-center gap-1.5 shrink-0">
                        {(!c.eligible || hasActive) && (
                          <span
                            className={cn(
                              "px-2 py-0.5 rounded border text-[10px] font-semibold",
                              !c.eligible
                                ? "bg-rose-50 text-rose-700 border-rose-200"
                                : "bg-amber-50 text-amber-700 border-amber-200"
                            )}
                          >
                            {!c.eligible
                              ? c.globalRevoked
                                ? "Thu hồi quyền"
                                : c.batchSuspended
                                  ? "Đình chỉ đợt"
                                  : "Đang thực tập"
                              : "Đang thực tập"}
                          </span>
                        )}
                        {c.classCode && (
                          <span className="px-2 py-0.5 rounded bg-slate-100 text-muted">{c.classCode}</span>
                        )}
                      </div>
                    </label>
                  );
                })
              )}
            </div>
          </div>

          <div className="space-y-1.5">
            <label className="block text-sm font-medium text-foreground">Nội dung trao đổi gửi HR</label>
            <textarea
              rows={3}
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              placeholder="Mô tả kế hoạch thực tập nội bộ, kỹ năng dự kiến đánh giá hoặc ghi chú cho HR..."
              className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2 border-t border-border">
            <Button variant="ghost" onClick={() => setIsCreateOpen(false)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              isLoading={createMutation.isPending}
              leftIcon={<Send className="h-4 w-4" />}
              onClick={handleSubmitCreate}
            >
              Gửi đề xuất tới HR
            </Button>
          </div>
        </div>
      </Modal>

      {/* Detail & Discussion Modal */}
      <Modal
        isOpen={Boolean(selectedProposal)}
        onClose={() => {
          setSelectedProposalId(null);
          lastSeenMsgCountRef.current = 0;
        }}
        title={selectedProposal?.title || "Chi tiết đề xuất"}
        size="lg"
      >
        {selectedProposal && (
          <div className="space-y-4 max-h-[75vh] overflow-y-auto pr-1">
            <div className="grid grid-cols-2 gap-3 rounded-xl bg-background/60 border border-border p-3.5 text-xs">
              <div>
                <span className="text-muted">Doanh nghiệp:</span>
                <p className="font-semibold text-foreground mt-0.5">{selectedProposal.companyName}</p>
              </div>
              <div>
                <span className="text-muted">Đợt thực tập IOC:</span>
                <p className="font-semibold text-indigo-700 mt-0.5">
                  {selectedProposal.iocBatchId} {selectedProposal.iocBatchName ? `• ${selectedProposal.iocBatchName}` : ""}
                  {selectedProposal.durationWeeks ? ` (${selectedProposal.durationWeeks} tuần)` : ""}
                </p>
              </div>
              <div>
                <span className="text-muted">Vị trí / Đề tài:</span>
                <p className="font-medium text-foreground mt-0.5">
                  {selectedProposal.position} {selectedProposal.topicName ? `— ${selectedProposal.topicName}` : ""}
                </p>
              </div>
              <div>
                <span className="text-muted">Trạng thái:</span>
                <p className="mt-0.5 font-semibold">
                  {getMentorLiveStatusMeta(selectedProposal).label}
                </p>
              </div>
            </div>

            <div>
              <h4 className="text-xs font-bold uppercase tracking-wider text-muted mb-2">
                Danh sách ứng viên đang tham gia ({selectedProposal.candidates.length})
              </h4>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {selectedProposal.candidates.map((c) => (
                  <div
                    key={c.userId}
                    className="rounded-lg border border-border bg-surface px-3 py-2 text-xs"
                  >
                    <p className="font-semibold text-foreground">{c.candidateName || "Ứng viên"}</p>
                    <p className="text-muted">{c.candidateEmail || c.userId}</p>
                  </div>
                ))}
              </div>
            </div>

            <ProposalChatPanel
              messages={selectedProposal.messages}
              participants={selectedProposal.participants}
              currentRole="MENTOR"
              currentUserId={currentUser?.id}
              canSend={
                selectedProposal.status !== "REJECTED" &&
                selectedProposal.status !== "CANCELLED" &&
                selectedProposal.createdJobStatus !== "CLOSED"
              }
              isSending={replyMutation.isPending}
              isLiveSyncing={isLiveChatFetching}
              placeholder={
                selectedProposal.createdJobStatus === "CLOSED"
                  ? "JD nội bộ đã đóng — cuộc trao đổi ở chế độ chỉ đọc."
                  : "Nhập nội dung trao đổi với HR (nhấn Enter để gửi)..."
              }
              onSend={(content) => replyMutation.mutate({ id: selectedProposal.id, content })}
            />

            {selectedProposal.status === "ACCEPTED" && selectedProposal.createdJobId && (
              <div className="flex items-center justify-between rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs text-emerald-800">
                <span className="flex items-center gap-2 font-semibold">
                  <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                  HR đã tạo JD nội bộ và ghi danh ứng viên vào đợt IOC.
                </span>
                <Button
                  size="sm"
                  variant="primary"
                  onClick={() => navigate(`/mentor/evaluations/create?jobId=${selectedProposal.createdJobId}`)}
                >
                  Đánh giá kỹ năng ngay
                </Button>
              </div>
            )}

            {selectedProposal.status === "REJECTED" && (
              <div className="flex items-center gap-2 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-800">
                <XCircle className="h-4 w-4 text-rose-600 shrink-0" />
                <span>
                  <strong>Lý do từ chối:</strong> {selectedProposal.hrNote}
                </span>
              </div>
            )}
          </div>
        )}
      </Modal>
    </div>
  );
}
