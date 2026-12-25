import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  MessageSquare,
  Plus,
  Calendar,
  CheckCircle2,
  Clock,
  Briefcase,
  ChevronRight,
  Sparkles,
  Search,
  Trash2,
  AlertCircle,
} from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { jobsApi, type JobPostingItem } from "../../api/endpoints/jobs.api";
import {
  useInterviewPracticeList,
  useInterviewPracticeQuota,
  useCreatePractice,
  useDeletePractice,
} from "../../features/interview-practice/hooks/useInterviewPractice";
import type { InterviewPracticeItem } from "../../api/endpoints/interviewPractice.api";
import { Card, CardContent } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Modal } from "../../components/common/Modal";
import { ListErrorState } from "../../components/feedback/ListErrorState";

const MAX_STORED_PRACTICES = Math.max(
  1,
  Number(import.meta.env.VITE_AI_PRACTICE_MAX_PER_USER || 50)
);

export const InterviewPracticeListPage: React.FC = () => {
  const navigate = useNavigate();
  const [isSelectJobOpen, setIsSelectJobOpen] = useState(false);
  const [selectedJobId, setSelectedJobId] = useState<string>("");
  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<"ALL" | "DONE" | "IN_PROGRESS">("ALL");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "score_desc">("newest");

  const {
    data: practices,
    isLoading: isPracticesLoading,
    isError: isPracticesError,
    refetch: refetchPractices,
    isFetching: isPracticesFetching,
  } = useInterviewPracticeList();
  const { data: practiceQuota } = useInterviewPracticeQuota();
  const createPracticeMutation = useCreatePractice();
  const deletePracticeMutation = useDeletePractice();
  const [practiceToDelete, setPracticeToDelete] = useState<InterviewPracticeItem | null>(null);
  const storedCount = practices?.length ?? 0;
  const isAtStorageLimit = storedCount >= MAX_STORED_PRACTICES;

  const filteredPractices = React.useMemo(() => {
    const raw = practices ?? [];
    const q = searchQuery.trim().toLowerCase();
    const list = raw.filter((item) => {
      if (statusFilter === "DONE" && item.status !== "DONE") return false;
      if (statusFilter === "IN_PROGRESS" && item.status === "DONE") return false;
      if (!q) return true;
      return (item.jobTitle || "").toLowerCase().includes(q) || item.id.toLowerCase().includes(q);
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "score_desc") {
        return (b.overallScore ?? -1) - (a.overallScore ?? -1);
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [practices, searchQuery, statusFilter, sortBy]);

  const handleOpenCreateModal = () => {
    if (isAtStorageLimit) {
      toast.error(
        `Bạn đã lưu tối đa ${MAX_STORED_PRACTICES} buổi luyện phỏng vấn. Vui lòng tự chọn xóa bớt trong lịch sử trước khi tạo mới.`
      );
      return;
    }
    setIsSelectJobOpen(true);
  };

  const {
    data: jobsRes,
    isLoading: isJobsLoading,
    isError: isJobsError,
    refetch: refetchJobs,
    isFetching: isJobsFetching,
  } = useQuery({
    queryKey: ["approvedJobsForInterview"],
    queryFn: () => jobsApi.getJobs({ status: "APPROVED" }),
    enabled: isSelectJobOpen,
  });

  const jobs: JobPostingItem[] = React.useMemo(() => {
    if (jobsRes?.data) {
      if (Array.isArray(jobsRes.data)) return jobsRes.data;
      if ("items" in jobsRes.data && Array.isArray(jobsRes.data.items)) return jobsRes.data.items;
    }
    return [];
  }, [jobsRes]);

  const handleStartPractice = () => {
    if (!selectedJobId) return;
    createPracticeMutation.mutate(
      { jobId: selectedJobId },
      {
        onSuccess: (res) => {
          setIsSelectJobOpen(false);
          setSelectedJobId("");
          if (res?.data?.id) {
            navigate(`/candidate/career/interviews/${res.data.id}`);
          }
        },
      }
    );
  };

  const getScoreBadge = (score?: number | null) => {
    if (score === null || score === undefined) return null;
    if (score >= 8) {
      return (
        <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200">
          {score} / 10
        </span>
      );
    }
    if (score >= 5) {
      return (
        <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-amber-50 text-amber-700 border border-amber-200">
          {score} / 10
        </span>
      );
    }
    return (
      <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-rose-50 text-rose-700 border border-rose-200">
        {score} / 10
      </span>
    );
  };

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="pb-4 border-b border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <span className="p-2 rounded-lg bg-primary-light text-primary">
              <MessageSquare className="h-6 w-6" />
            </span>
            <div>
              <h1 className="text-2xl font-bold text-foreground">
                Luyện Phỏng Vấn Với AI
              </h1>
              <p className="text-xs text-muted mt-0.5">
                Mô phỏng phỏng vấn thực chiến theo JD, nhận điểm và nhận xét chi tiết từng câu từ AI
              </p>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          {practiceQuota && (
            <span className="text-xs font-medium px-2.5 py-1 rounded-full bg-slate-100 text-slate-700 border border-border">
              Hôm nay: {practiceQuota.used} / {practiceQuota.limit}
            </span>
          )}
          <span className="text-xs font-medium px-2.5 py-1 rounded-full bg-slate-100 text-slate-700 border border-border">
            Đã lưu: {storedCount} / {MAX_STORED_PRACTICES}
          </span>
          <Button
            variant="primary"
            size="sm"
            onClick={handleOpenCreateModal}
            leftIcon={<Plus className="h-4 w-4" />}
          >
            Bắt đầu buổi luyện mới
          </Button>
        </div>
      </div>

      {isAtStorageLimit && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 flex items-start gap-2.5">
          <AlertCircle className="h-4 w-4 shrink-0 mt-0.5 text-amber-600" />
          <span>
            Bạn đã đạt giới hạn lưu trữ tối đa <strong>{MAX_STORED_PRACTICES}</strong> buổi luyện phỏng vấn. Vui lòng tự chọn xóa bớt trong lịch sử bên dưới trước khi tạo buổi mới.
          </span>
        </div>
      )}

      {/* List of practices */}
      {isPracticesLoading ? (
        <div className="space-y-4 animate-pulse">
          <div className="h-28 bg-slate-200/80 rounded-xl" />
          <div className="h-28 bg-slate-200/80 rounded-xl" />
        </div>
      ) : isPracticesError ? (
        <ListErrorState
          title="Không thể tải danh sách buổi luyện phỏng vấn"
          message="Đã xảy ra lỗi khi tải dữ liệu. Vui lòng thử lại."
          onRetry={() => void refetchPractices()}
          isRetrying={isPracticesFetching}
        />
      ) : !practices || practices.length === 0 ? (
        <Card className="border-dashed border-2 border-border p-10 text-center">
          <div className="inline-flex p-3 rounded-full bg-primary-light text-primary mb-3">
            <Sparkles className="w-6 h-6" />
          </div>
          <h3 className="text-sm font-semibold text-foreground">
            Chưa có buổi luyện phỏng vấn nào
          </h3>
          <p className="text-xs text-muted mt-1 max-w-sm mx-auto">
            Hãy chọn một tin tuyển dụng (JD) phù hợp để AI sinh 5 câu hỏi phỏng vấn và bắt đầu luyện tập ngay!
          </p>
          <div className="mt-4">
            <Button
              variant="primary"
              size="sm"
              onClick={() => setIsSelectJobOpen(true)}
              leftIcon={<Plus className="h-4 w-4" />}
            >
              Tạo phiên đầu tiên
            </Button>
          </div>
        </Card>
      ) : (
        <div className="space-y-4">
          <div className="flex flex-col sm:flex-row gap-2.5 bg-surface p-3 rounded-xl border border-border">
            <div className="relative flex-1">
              <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Tìm theo tiêu đề vị trí (JD)..."
                className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-background text-foreground placeholder:text-muted outline-none focus:border-primary"
              />
            </div>
            <select
              aria-label="Lọc trạng thái buổi luyện"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as typeof statusFilter)}
              className="rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="DONE">Đã hoàn thành</option>
              <option value="IN_PROGRESS">Đang luyện tập</option>
            </select>
            <select
              aria-label="Sắp xếp buổi luyện phỏng vấn"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="score_desc">Điểm cao nhất</option>
            </select>
          </div>

          {filteredPractices.length === 0 ? (
            <Card>
              <CardContent className="py-10 text-center text-xs text-muted">
                Không có buổi luyện phỏng vấn nào khớp với bộ lọc hiện tại.
              </CardContent>
            </Card>
          ) : (
        <div className="grid grid-cols-1 gap-4">
          {filteredPractices.map((item: InterviewPracticeItem) => (
            <Card
              key={item.id}
              hoverable
              className="border-border cursor-pointer transition-all"
              onClick={() => navigate(`/candidate/career/interviews/${item.id}`)}
            >
              <CardContent className="p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="space-y-2 flex-1">
                  <div className="flex items-center gap-2 flex-wrap">
                    <Badge variant={item.status === "DONE" ? "verified" : "default"}>
                      {item.status === "DONE" ? (
                        <span className="flex items-center gap-1">
                          <CheckCircle2 className="w-3 h-3 text-emerald-600" /> Hoàn thành
                        </span>
                      ) : (
                        <span className="flex items-center gap-1">
                          <Clock className="w-3 h-3 text-amber-600" /> Đang luyện tập
                        </span>
                      )}
                    </Badge>
                    {getScoreBadge(item.overallScore)}
                    <span className="text-[11px] text-muted flex items-center gap-1">
                      <Calendar className="w-3 h-3" />
                      {new Date(item.createdAt).toLocaleDateString("vi-VN")}
                    </span>
                  </div>

                  <h3 className="text-base font-bold text-foreground hover:text-primary transition-colors">
                    {item.jobTitle}
                  </h3>

                  {item.summary && (
                    <p className="text-xs text-muted line-clamp-1 italic">
                      &quot;{item.summary}&quot;
                    </p>
                  )}
                </div>

                <div className="flex items-center gap-2 shrink-0">
                  <Button
                    variant="outline"
                    size="sm"
                    rightIcon={<ChevronRight className="w-4 h-4" />}
                    onClick={(e) => {
                      e.stopPropagation();
                      navigate(`/candidate/career/interviews/${item.id}`);
                    }}
                  >
                    {item.status === "DONE" ? "Xem kết quả" : "Tiếp tục làm"}
                  </Button>
                  <button
                    type="button"
                    title="Xóa bài thực hành này"
                    onClick={(e) => {
                      e.stopPropagation();
                      setPracticeToDelete(item);
                    }}
                    className="p-2 rounded-lg text-muted hover:text-red-500 hover:bg-red-50 dark:hover:bg-red-950/30 transition-all border border-transparent hover:border-red-200 cursor-pointer"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
          )}
        </div>
      )}

      {/* Modal Choose JD */}
      <Modal
        isOpen={isSelectJobOpen}
        onClose={() => setIsSelectJobOpen(false)}
        title="Chọn Vị Trí Để Luyện Phỏng Vấn"
        description="AI sẽ phân tích JD bạn chọn để tạo 3 câu hỏi chuyên môn và 2 câu hỏi hành vi"
        size="md"
        footer={
          <div className="flex items-center justify-end gap-2 w-full">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setIsSelectJobOpen(false)}
              disabled={createPracticeMutation.isPending}
            >
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={createPracticeMutation.isPending}
              disabled={!selectedJobId || createPracticeMutation.isPending}
              onClick={handleStartPractice}
              leftIcon={<Sparkles className="w-4 h-4" />}
            >
              Sinh câu hỏi & Bắt đầu
            </Button>
          </div>
        }
      >
        <div className="space-y-4">
          {isJobsLoading ? (
            <div className="p-4 text-center text-xs text-muted animate-pulse">
              Đang tải danh sách việc làm...
            </div>
          ) : isJobsError ? (
            <ListErrorState
              title="Không thể tải danh sách tin tuyển dụng"
              message="Vui lòng thử lại để chọn JD luyện phỏng vấn."
              onRetry={() => void refetchJobs()}
              isRetrying={isJobsFetching}
              className="p-5"
            />
          ) : jobs.length === 0 ? (
            <div className="p-4 text-center text-xs text-muted">
              Hiện chưa có tin tuyển dụng nào được duyệt.
            </div>
          ) : (
            <div className="space-y-2 max-h-80 overflow-y-auto pr-1">
              {jobs.map((j) => (
                <div
                  key={j.id}
                  onClick={() => setSelectedJobId(j.id)}
                  className={`p-3 rounded-xl border text-xs cursor-pointer transition-all flex items-center justify-between gap-3 ${
                    selectedJobId === j.id
                      ? "border-primary bg-primary-light/50 font-medium text-foreground"
                      : "border-border hover:bg-slate-50 text-slate-700"
                  }`}
                >
                  <div className="space-y-1 flex-1">
                    <p className="font-semibold text-foreground text-sm">{j.title}</p>
                    <p className="text-muted flex items-center gap-2">
                      <Briefcase className="w-3 h-3" />
                      {j.companyName} · {j.location}
                    </p>
                  </div>
                  <input
                    type="radio"
                    name="selectedJob"
                    checked={selectedJobId === j.id}
                    onChange={() => setSelectedJobId(j.id)}
                    className="accent-primary"
                  />
                </div>
              ))}
            </div>
          )}
        </div>
      </Modal>

      {/* Modal Confirm Delete Practice */}
      <Modal
        isOpen={Boolean(practiceToDelete)}
        onClose={() => !deletePracticeMutation.isPending && setPracticeToDelete(null)}
        title="Xác nhận xóa bài thực hành"
        size="sm"
        footer={
          <div className="flex items-center justify-end gap-2 w-full">
            <Button
              variant="outline"
              size="sm"
              disabled={deletePracticeMutation.isPending}
              onClick={() => setPracticeToDelete(null)}
            >
              Hủy
            </Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={deletePracticeMutation.isPending}
              disabled={deletePracticeMutation.isPending}
              onClick={() => {
                if (!practiceToDelete) return;
                deletePracticeMutation.mutate(practiceToDelete.id, {
                  onSuccess: () => {
                    setPracticeToDelete(null);
                  },
                });
              }}
              leftIcon={<Trash2 className="w-4 h-4" />}
            >
              Xác nhận xóa
            </Button>
          </div>
        }
      >
        <div className="space-y-3">
          <div className="flex items-start gap-3">
            <div className="p-2 rounded-full bg-rose-50 text-rose-600 shrink-0">
              <AlertCircle className="w-5 h-5" />
            </div>
            <div className="space-y-1">
              <p className="text-sm text-foreground">
                Bạn có chắc chắn muốn xóa bài thực hành cho vị trí{" "}
                <strong className="text-foreground font-semibold">
                  &quot;{practiceToDelete?.jobTitle}&quot;
                </strong>{" "}
                không?
              </p>
              <p className="text-xs text-muted">
                Toàn bộ câu hỏi, câu trả lời, nhận xét và điểm số của buổi luyện tập này sẽ bị xóa vĩnh viễn và không thể khôi phục.
              </p>
            </div>
          </div>
        </div>
      </Modal>
    </div>
  );
};

export default InterviewPracticeListPage;
