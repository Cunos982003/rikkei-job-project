import { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  Plus,
  Briefcase,
  AlertCircle,
  RefreshCw,
  Eye,
  Lock,
  ChevronLeft,
  ChevronRight,
  Filter,
  FileText,
  Kanban,
  Search,
  ArrowUpDown,
  RotateCcw,
} from "lucide-react";
import { toast } from "sonner";
import { hrJobsApi, type JobListItem } from "../../api/endpoints/hrJobs.api";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Input } from "../../components/common/Input";
import { Modal } from "../../components/common/Modal";
import { JobStatusBadge } from "../../components/hr/JobStatusBadge";
import { LEVEL_LABELS, TYPE_LABELS } from "../../utils/jobLabels";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

export function HrJobsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [selectedStatus, setSelectedStatus] = useState<string>("ALL");
  const [selectedVisibility, setSelectedVisibility] = useState<string>("ALL");
  const [selectedLevel, setSelectedLevel] = useState<string>("ALL");
  const [selectedType, setSelectedType] = useState<string>("ALL");
  const [selectedSort, setSelectedSort] = useState<string>("updated_desc");
  const [searchInput, setSearchInput] = useState<string>("");
  const [debouncedSearch, setDebouncedSearch] = useState<string>("");
  const [currentPage, setCurrentPage] = useState(0);
  const pageSize = 10;

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = searchInput.trim();
      setDebouncedSearch((prev) => {
        if (prev !== trimmed) {
          setCurrentPage(0);
        }
        return trimmed;
      });
    }, 350);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  const hasActiveFilters =
    selectedStatus !== "ALL" ||
    selectedVisibility !== "ALL" ||
    selectedLevel !== "ALL" ||
    selectedType !== "ALL" ||
    selectedSort !== "updated_desc" ||
    searchInput.trim().length > 0;

  const handleResetFilters = () => {
    setSelectedStatus("ALL");
    setSelectedVisibility("ALL");
    setSelectedLevel("ALL");
    setSelectedType("ALL");
    setSelectedSort("updated_desc");
    setSearchInput("");
    setDebouncedSearch("");
    setCurrentPage(0);
  };

  // Modal đóng tin
  const [closingJob, setClosingJob] = useState<JobListItem | null>(null);

  const {
    data: response,
    isLoading,
    isError,
    error,
    refetch,
  } = useQuery({
    queryKey: [
      "hr",
      "jobs",
      {
        status: selectedStatus,
        visibility: selectedVisibility,
        level: selectedLevel,
        type: selectedType,
        q: debouncedSearch,
        sort: selectedSort,
        page: currentPage,
        size: pageSize,
      },
    ],
    queryFn: async () => {
      const res = await hrJobsApi.getMyJobs({
        status: selectedStatus === "ALL" ? undefined : selectedStatus,
        visibility: selectedVisibility === "ALL" ? undefined : selectedVisibility,
        level: selectedLevel === "ALL" ? undefined : selectedLevel,
        type: selectedType === "ALL" ? undefined : selectedType,
        q: debouncedSearch || undefined,
        sort: selectedSort,
        page: currentPage,
        size: pageSize,
      });
      return res.data;
    },
  });

  const resyncMutation = useMutation({
    mutationFn: (id: string) => hrJobsApi.resyncPrivateJobIoc(id),
    onSuccess: () => {
      toast.success("Đã đồng bộ lại ứng viên IOC thành công");
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Đồng bộ IOC chưa hoàn tất, vui lòng thử lại sau"));
      }
    },
  });

  const jobs: JobListItem[] = response?.items ?? [];
  const pagination = response?.pagination;
  const totalElements = pagination?.totalElements ?? 0;
  const totalPages = pagination?.totalPages ?? 0;

  // Mutation đóng tin
  const closeMutation = useMutation({
    mutationFn: async (id: string) => {
      return await hrJobsApi.closeJob(id);
    },
    onSuccess: () => {
      toast.success("Đã đóng tin tuyển dụng thành công");
      setClosingJob(null);
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
    },
  });

  const handleConfirmClose = () => {
    if (closingJob) {
      closeMutation.mutate(closingJob.id);
    }
  };

  const statusOptions: { value: string; label: string }[] = [
    { value: "ALL", label: "Tất cả trạng thái" },
    { value: "DRAFT", label: "Bản nháp" },
    { value: "PENDING", label: "Chờ duyệt" },
    { value: "APPROVED", label: "Đã duyệt" },
    { value: "REJECTED", label: "Bị trả lại" },
    { value: "CLOSED", label: "Đã đóng" },
    { value: "EXPIRED", label: "Hết hạn" },
  ];

  return (
    <div className="w-full space-y-4">
      {/* Tiêu đề trang */}
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground">Tin Tuyển Dụng</h1>
          <p className="mt-0.5 text-xs text-muted">
            Quản lý các tin tuyển dụng (JD) và kỹ năng yêu cầu của doanh nghiệp.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            onClick={() => navigate("/hr/internal-proposals")}
          >
            Đề xuất từ Mentor
          </Button>
          <Button
            variant="primary"
            leftIcon={<Plus className="h-4 w-4" />}
            onClick={() => navigate("/hr/jobs/new")}
          >
            Tạo tin mới
          </Button>
        </div>
      </div>

      {/* Thanh lọc trạng thái & phạm vi hiển thị */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2 overflow-x-auto pb-1">
          <Filter className="h-4 w-4 text-muted shrink-0 ml-1 mr-1" />
          {statusOptions.map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => {
                setSelectedStatus(opt.value);
                setCurrentPage(0);
              }}
              className={cn(
                "px-3 py-1.5 text-xs font-semibold rounded-lg border transition-all whitespace-nowrap cursor-pointer",
                selectedStatus === opt.value
                  ? "bg-primary text-white border-primary shadow-xs"
                  : "bg-surface text-muted hover:text-foreground border-border hover:bg-slate-50"
              )}
            >
              {opt.label}
            </button>
          ))}
        </div>

        <div className="inline-flex rounded-lg border border-border bg-slate-100 p-0.5 shrink-0">
          {[
            { value: "ALL", label: "Tất cả" },
            { value: "PUBLIC", label: "Công khai" },
            { value: "PRIVATE", label: "Nội bộ (Private)" },
          ].map((v) => (
            <button
              key={v.value}
              type="button"
              onClick={() => {
                setSelectedVisibility(v.value);
                setCurrentPage(0);
              }}
              className={cn(
                "px-2.5 py-1 text-xs font-semibold rounded-md transition-all cursor-pointer",
                selectedVisibility === v.value
                  ? "bg-white text-foreground shadow-xs"
                  : "text-muted hover:text-foreground"
              )}
            >
              {v.label}
            </button>
          ))}
        </div>
      </div>

      {/* Thanh tìm kiếm, lọc cấp bậc/hình thức & sắp xếp */}
      <div className="flex flex-col lg:flex-row gap-2.5 items-stretch lg:items-center">
        <div className="flex-1 min-w-0">
          <Input
            type="search"
            placeholder="Tìm theo tiêu đề tin, vị trí, thành phố hoặc tên Mentor..."
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            leftIcon={<Search className="h-4 w-4" />}
          />
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label="Lọc theo cấp bậc"
            value={selectedLevel}
            onChange={(e) => {
              setSelectedLevel(e.target.value);
              setCurrentPage(0);
            }}
            className="h-9 rounded-lg border border-border bg-surface px-3 text-xs font-medium text-foreground outline-none focus:border-primary"
          >
            <option value="ALL">Tất cả cấp bậc</option>
            <option value="INTERN">Thực tập (Intern)</option>
            <option value="FRESHER">Fresher</option>
            <option value="JUNIOR">Junior</option>
            <option value="MID">Mid-level</option>
            <option value="MIDDLE">Middle</option>
            <option value="SENIOR">Senior</option>
          </select>

          <select
            aria-label="Lọc theo hình thức"
            value={selectedType}
            onChange={(e) => {
              setSelectedType(e.target.value);
              setCurrentPage(0);
            }}
            className="h-9 rounded-lg border border-border bg-surface px-3 text-xs font-medium text-foreground outline-none focus:border-primary"
          >
            <option value="ALL">Tất cả hình thức</option>
            <option value="FULLTIME">Toàn thời gian</option>
            <option value="PARTTIME">Bán thời gian</option>
            <option value="INTERNSHIP">Thực tập</option>
          </select>

          <div className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-surface px-2.5 h-9">
            <ArrowUpDown className="h-3.5 w-3.5 text-muted shrink-0" />
            <select
              aria-label="Sắp xếp tin tuyển dụng"
              value={selectedSort}
              onChange={(e) => {
                setSelectedSort(e.target.value);
                setCurrentPage(0);
              }}
              className="bg-transparent text-xs font-medium text-foreground outline-none cursor-pointer"
            >
              <option value="updated_desc">Cập nhật mới nhất</option>
              <option value="updated_asc">Cập nhật cũ nhất</option>
              <option value="deadline_asc">Hạn nộp gần nhất</option>
              <option value="deadline_desc">Hạn nộp xa nhất</option>
              <option value="title_asc">Tiêu đề A → Z</option>
              <option value="title_desc">Tiêu đề Z → A</option>
            </select>
          </div>

          {hasActiveFilters && (
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
              onClick={handleResetFilters}
            >
              Đặt lại
            </Button>
          )}
        </div>
      </div>

      {/* Nội dung danh sách */}
      {isLoading ? (
        <Card>
          <CardContent className="py-12 text-center text-sm text-muted">
            Đang tải danh sách tin tuyển dụng...
          </CardContent>
        </Card>
      ) : isError ? (
        <div className="p-4 rounded-xl border border-rose-200 bg-rose-50 flex items-center justify-between gap-3 text-danger text-sm">
          <div className="flex items-center gap-2">
            <AlertCircle className="h-5 w-5 shrink-0" />
            <span>
              Lỗi khi tải dữ liệu:{" "}
              {error instanceof Error ? error.message : "Vui lòng kiểm tra lại kết nối"}
            </span>
          </div>
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
            onClick={() => refetch()}
          >
            Thử lại
          </Button>
        </div>
      ) : jobs.length === 0 ? (
        <Card>
          <CardContent className="py-16 text-center space-y-3">
            <Briefcase className="h-10 w-10 text-muted mx-auto" />
            <h3 className="text-base font-semibold text-foreground">
              Không có tin tuyển dụng nào
            </h3>
            <p className="text-sm text-muted max-w-md mx-auto">
              {!hasActiveFilters
                ? "Doanh nghiệp của bạn chưa tạo tin tuyển dụng nào. Hãy bắt đầu tạo tin ngay hôm nay!"
                : "Không tìm thấy tin tuyển dụng nào phù hợp với bộ lọc hoặc từ khóa đã chọn."}
            </p>
            {!hasActiveFilters ? (
              <Button
                variant="primary"
                size="sm"
                leftIcon={<Plus className="h-4 w-4" />}
                onClick={() => navigate("/hr/jobs/new")}
                className="mt-2"
              >
                Tạo tin tuyển dụng đầu tiên
              </Button>
            ) : (
              <Button
                variant="outline"
                size="sm"
                leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
                onClick={handleResetFilters}
                className="mt-2"
              >
                Đặt lại bộ lọc
              </Button>
            )}
          </CardContent>
        </Card>
      ) : (
        <Card>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-border bg-slate-50 text-xs font-semibold text-muted uppercase">
                <tr>
                  <th className="px-3 py-3">Tiêu đề tin</th>
                  <th className="px-3 py-3">Vị trí</th>
                  <th className="px-3 py-3">Cấp bậc</th>
                  <th className="px-3 py-3">Hình thức</th>
                  <th className="px-3 py-3">Hạn nộp</th>
                  <th className="px-3 py-3">Trạng thái</th>
                  <th className="px-3 py-3">Cập nhật</th>
                  <th className="px-3 py-3 text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {jobs.map((job) => {
                  const isPrivate = job.visibility === "PRIVATE";
                  const showResync = isPrivate && job.iocSyncStatus === "PARTIAL_FAILED";
                  const showEdit = !(isPrivate && job.status === "APPROVED") && !showResync;
                  const showClose = job.status !== "CLOSED";
                  const secondarySummary = isPrivate
                    ? [
                        job.assignedMentorName ? `Mentor: ${job.assignedMentorName}` : "Chưa gán Mentor",
                        `${job.enrolledCandidateCount ?? job.quantity ?? 0} UV`,
                      ].join(" • ")
                    : [
                        job.city?.trim() || "Toàn quốc",
                        `Tuyển ${job.quantity ?? 1} • ${job.requiredSkillCount ?? 0} KN`,
                      ].join(" • ");

                  return (
                    <tr key={job.id} className="hover:bg-slate-50/60 transition-colors h-[76px]">
                      <td
                        className="px-5 py-3.5 font-semibold text-foreground max-w-[290px] align-middle cursor-pointer hover:text-primary transition-colors"
                        onClick={() => navigate(`/hr/jobs/${job.id}`)}
                      >
                        <span className="block max-w-[260px] truncate leading-5" title={job.title}>
                          {job.title}
                        </span>
                        <div
                          className="mt-1.5 flex items-center gap-1.5 max-w-[270px] text-[11px] font-medium whitespace-nowrap overflow-hidden"
                          title={secondarySummary}
                        >
                          {isPrivate ? (
                            <>
                              <span className="shrink-0 px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 border border-indigo-200">
                                Nội bộ
                              </span>
                              <span className="shrink-0 px-1.5 py-0.5 rounded bg-emerald-50 text-emerald-700 border border-emerald-200">
                                {job.iocBatchId || "IOC"}
                              </span>
                            </>
                          ) : (
                            <>
                              <span className="shrink-0 px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 border border-slate-200">
                                Công khai
                              </span>
                              <span className="shrink-0 px-1.5 py-0.5 rounded bg-sky-50 text-sky-700 border border-sky-200">
                                {TYPE_LABELS[job.type] || job.type}
                              </span>
                            </>
                          )}
                          <span className="truncate text-slate-500">{secondarySummary}</span>
                        </div>
                      </td>
                      <td className="px-3 py-3.5 text-muted align-middle whitespace-nowrap">
                        <span className="block max-w-[150px] truncate" title={job.position}>
                          {job.position}
                        </span>
                      </td>
                      <td className="px-4 py-3.5 text-muted align-middle whitespace-nowrap">
                        {LEVEL_LABELS[job.level] || job.level}
                      </td>
                      <td className="px-4 py-3.5 text-muted align-middle whitespace-nowrap">
                        {TYPE_LABELS[job.type] || job.type}
                      </td>
                      <td className="px-4 py-3.5 text-muted font-mono text-xs align-middle whitespace-nowrap">
                        {job.deadline}
                      </td>
                      <td className="px-4 py-3.5 align-middle whitespace-nowrap">
                        <JobStatusBadge status={job.status} />
                      </td>
                      <td className="px-4 py-3.5 text-muted text-xs align-middle whitespace-nowrap">
                        {job.updatedAt ? new Date(job.updatedAt).toLocaleDateString("vi-VN") : "—"}
                      </td>
                      <td className="px-5 py-3.5 text-right align-middle">
                        <div className="inline-flex items-center justify-end gap-1.5 whitespace-nowrap">
                          <Button
                            variant="outline"
                            size="sm"
                            className="w-[116px] justify-center"
                            leftIcon={<Kanban className="h-3.5 w-3.5" />}
                            onClick={() => navigate(`/hr/jobs/${job.id}/board`)}
                          >
                            Bảng Kanban
                          </Button>

                          <Button
                            variant="outline"
                            size="sm"
                            className="w-[88px] justify-center"
                            leftIcon={<FileText className="h-3.5 w-3.5" />}
                            onClick={() => navigate(`/hr/jobs/${job.id}`)}
                          >
                            Chi tiết
                          </Button>

                          <div className="w-[112px] flex justify-center">
                            {showResync ? (
                              <Button
                                variant="outline"
                                size="sm"
                                className="w-full justify-center text-amber-700 border-amber-300 bg-amber-50 hover:bg-amber-100"
                                isLoading={resyncMutation.isPending}
                                leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
                                onClick={() => resyncMutation.mutate(job.id)}
                              >
                                Đồng bộ IOC
                              </Button>
                            ) : showEdit ? (
                              <Button
                                variant="outline"
                                size="sm"
                                className="w-full justify-center"
                                leftIcon={<Eye className="h-3.5 w-3.5" />}
                                onClick={() => navigate(`/hr/jobs/${job.id}/edit`)}
                              >
                                {job.status === "PENDING" || job.status === "CLOSED" || job.status === "EXPIRED" ? "Xem" : "Sửa"}
                              </Button>
                            ) : null}
                          </div>

                          <div className="w-[74px] flex justify-end">
                            {showClose ? (
                              <Button
                                variant="ghost"
                                size="sm"
                                className="w-full justify-center text-danger hover:bg-rose-50 hover:text-danger"
                                leftIcon={<Lock className="h-3.5 w-3.5" />}
                                onClick={() => setClosingJob(job)}
                              >
                                Đóng
                              </Button>
                            ) : null}
                          </div>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {/* Phân trang */}
          {totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-border px-5 py-3 text-xs text-muted">
              <div>
                Tổng số <strong>{totalElements}</strong> tin tuyển dụng
              </div>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={currentPage === 0}
                  onClick={() => setCurrentPage((p) => Math.max(0, p - 1))}
                  leftIcon={<ChevronLeft className="h-4 w-4" />}
                >
                  Trước
                </Button>
                <span>
                  Trang <strong>{currentPage + 1}</strong> / {totalPages}
                </span>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={currentPage >= totalPages - 1}
                  onClick={() => setCurrentPage((p) => p + 1)}
                  rightIcon={<ChevronRight className="h-4 w-4" />}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </Card>
      )}

      {/* Modal xác nhận đóng tin */}
      <Modal
        isOpen={closingJob !== null}
        onClose={() => setClosingJob(null)}
        title="Xác nhận đóng tin tuyển dụng"
        description="Bạn có chắc chắn muốn đóng tin tuyển dụng này không?"
        footer={
          <div className="flex items-center justify-end gap-2">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setClosingJob(null)}
              disabled={closeMutation.isPending}
            >
              Hủy
            </Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={closeMutation.isPending}
              onClick={handleConfirmClose}
            >
              Xác nhận đóng tin
            </Button>
          </div>
        }
      >
        <p className="text-sm text-foreground">
          Tin tuyển dụng: <strong>{closingJob?.title}</strong>
        </p>
        <p className="mt-2 text-xs text-muted">
          Sau khi đóng, tin sẽ chuyển sang chế độ chỉ xem ở cả phía doanh nghiệp và ứng viên, không thể chỉnh sửa hoặc xử lý thêm đơn ứng tuyển/phỏng vấn/Offer thuộc tin này.
        </p>
      </Modal>
    </div>
  );
}