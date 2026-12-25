import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "../../store/useAuthStore";
import { Card, CardContent } from "../../components/common/Card";
import { Badge } from "../../components/common/Badge";
import { Button } from "../../components/common/Button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "../../components/ui/dialog";
import {
  Users,
  Clock,
  CheckCircle2,
  AlertTriangle,
  Search,
  Plus,
  Eye,
  ClipboardCheck,
  Loader2,
  RefreshCw,
  CalendarDays,
  FolderKanban,
  Award,
  BookOpen,
  X,
} from "lucide-react";
import {
  evaluationApi,
  type MentorStudentItemDto,
} from "../../api/endpoints/evaluation.api";
import { learningApi } from "../../api/endpoints/learning.api";
import {
  FIVE_SCALE_LABELS,
  scoreToFiveLevel,
  scoreToFiveScale,
} from "../../features/profile/utils/evaluationUtils";

type StatusFilter = "ALL" | "PENDING" | "DRAFT" | "SUBMITTED" | "OVERDUE";

const PAGE_SIZE = 10;

function formatDateShort(value?: string | null): string {
  if (!value) return "—";
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleDateString("vi-VN");
}

function formatDateRange(start?: string | null, end?: string | null): string {
  if (!start && !end) return "Chưa cập nhật";
  return `${formatDateShort(start)} – ${formatDateShort(end)}`;
}

function buildStudentEvalLink(
  student: MentorStudentItemDto,
  forceCreateNew = false
): string {
  if (!forceCreateNew && student.evaluationId) {
    return `/mentor/evaluations/${student.evaluationId}`;
  }
  const params = new URLSearchParams({
    context: "INTERNSHIP",
    userId: student.userId,
    batchId: student.batchId,
    candidateName: student.fullName,
    label: student.batchName,
  });
  if (forceCreateNew) {
    params.set("mode", "new");
  }
  return `/mentor/evaluations/create?${params.toString()}`;
}

export function MentorStudentsPage() {
  const navigate = useNavigate();
  const { user } = useAuthStore();

  const [searchTerm, setSearchTerm] = useState("");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
  const [batchFilter, setBatchFilter] = useState("");
  const [sortBy, setSortBy] = useState<"name_asc" | "name_desc" | "score_desc" | "due_asc">("name_asc");
  const [currentPage, setCurrentPage] = useState(1);
  const [selectedStudent, setSelectedStudent] =
    useState<MentorStudentItemDto | null>(null);

  const {
    data: students = [],
    isLoading,
    isError,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: ["mentor-students"],
    queryFn: () => evaluationApi.getMentorStudents(),
  });

  const { data: selectedSummary, isLoading: summaryLoading } = useQuery({
    queryKey: [
      "mentor-candidate-summary",
      selectedStudent?.userId ?? "",
      selectedStudent?.batchId ?? "",
    ],
    queryFn: () =>
      evaluationApi.getCandidateEvaluationSummary(
        selectedStudent!.userId,
        selectedStudent!.batchId
      ),
    enabled: Boolean(selectedStudent?.userId),
  });

  const { data: selectedEvaluations = [], isLoading: evalHistoryLoading } =
    useQuery({
      queryKey: ["mentor-student-evaluations", selectedStudent?.userId ?? ""],
      queryFn: () =>
        evaluationApi.getMentorStudentEvaluations(selectedStudent!.userId),
      enabled: Boolean(selectedStudent?.userId),
    });

  const {
    data: selectedLearningPathRes,
    isLoading: learningPathLoading,
    isError: learningPathError,
  } = useQuery({
    queryKey: ["mentor-student-learning-path", selectedStudent?.userId ?? ""],
    queryFn: () =>
      learningApi.getMentorCandidateLearningPath(selectedStudent!.userId),
    enabled: Boolean(selectedStudent?.userId),
    retry: false,
  });
  const selectedLearningPath = selectedLearningPathRes?.data ?? null;

  const batchOptions = useMemo(() => {
    const map = new Map<string, string>();
    for (const s of students) {
      if (s.batchId && !map.has(s.batchId)) {
        map.set(s.batchId, s.batchName || s.batchId);
      }
    }
    return Array.from(map.entries()).map(([batchId, batchName]) => ({
      batchId,
      batchName,
    }));
  }, [students]);

  const stats = useMemo(() => {
    const total = students.length;
    const submitted = students.filter(
      (s) => s.evaluationStatus === "SUBMITTED"
    ).length;
    const draft = students.filter((s) => s.evaluationStatus === "DRAFT").length;
    const pendingOnly = students.filter(
      (s) => s.evaluationStatus === "PENDING"
    ).length;
    const awaiting = pendingOnly + draft;
    const overdue = students.filter((s) => Boolean(s.overdue)).length;
    return { total, submitted, draft, pendingOnly, awaiting, overdue };
  }, [students]);

  const filteredStudents = useMemo(() => {
    const keyword = searchTerm.trim().toLowerCase();
    return students.filter((s) => {
      if (batchFilter && s.batchId !== batchFilter) return false;
      if (statusFilter === "PENDING" && s.evaluationStatus !== "PENDING")
        return false;
      if (statusFilter === "DRAFT" && s.evaluationStatus !== "DRAFT")
        return false;
      if (statusFilter === "SUBMITTED" && s.evaluationStatus !== "SUBMITTED")
        return false;
      if (statusFilter === "OVERDUE" && !s.overdue) return false;

      if (!keyword) return true;
      const haystack = [
        s.fullName,
        s.email,
        s.groupName,
        s.topicName,
        s.batchName,
        s.batchId,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase();
      return haystack.includes(keyword);
    }).sort((a, b) => {
      if (sortBy === "name_desc") return (b.fullName || "").localeCompare(a.fullName || "", "vi");
      if (sortBy === "score_desc") {
        return (b.evaluationAverageScore ?? b.finalScore ?? -1) - (a.evaluationAverageScore ?? a.finalScore ?? -1);
      }
      if (sortBy === "due_asc") {
        const da = a.endDate ? new Date(a.endDate).getTime() : Number.MAX_SAFE_INTEGER;
        const db = b.endDate ? new Date(b.endDate).getTime() : Number.MAX_SAFE_INTEGER;
        return da - db;
      }
      return (a.fullName || "").localeCompare(b.fullName || "", "vi");
    });
  }, [students, searchTerm, statusFilter, batchFilter, sortBy]);

  const totalPages = Math.max(1, Math.ceil(filteredStudents.length / PAGE_SIZE));
  const safePage = Math.min(currentPage, totalPages);
  const pagedStudents = useMemo(() => {
    const start = (safePage - 1) * PAGE_SIZE;
    return filteredStudents.slice(start, start + PAGE_SIZE);
  }, [filteredStudents, safePage]);

  const hasActiveFilter =
    searchTerm.trim() !== "" || statusFilter !== "ALL" || batchFilter !== "";

  const resetFilters = () => {
    setSearchTerm("");
    setStatusFilter("ALL");
    setBatchFilter("");
    setCurrentPage(1);
  };

  return (
    <div className="space-y-4">
      {/* Header */}
      <div className="pb-3 border-b border-border flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div className="min-w-0">
          <h1 className="text-xl font-bold text-foreground">
            Thực tập sinh của tôi &amp; Đánh giá năng lực
          </h1>
          <p className="text-xs text-muted mt-0.5 truncate">
            Mentor: <strong className="text-foreground">{user?.fullName}</strong>{" "}
            • Theo dõi tiến độ thực tập IOC, hạn đánh giá và lịch sử phiếu điểm
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <Button
            variant="outline"
            size="sm"
            leftIcon={
              <RefreshCw
                className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`}
              />
            }
            onClick={() => void refetch()}
          >
            Làm mới
          </Button>
          <Button
            variant="outline"
            size="sm"
            onClick={() => navigate("/mentor/evaluations")}
          >
            Phiếu &amp; Lịch đánh giá
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="h-4 w-4" />}
            onClick={() => navigate("/mentor/evaluations/create?mode=new")}
          >
            Tạo đánh giá mới
          </Button>
        </div>
      </div>

      {/* 4 KPI Summary Cards (Spec §4) */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <Card>
          <CardContent className="p-4 flex items-center gap-3.5">
            <div className="p-2.5 rounded-xl bg-blue-500/10 text-blue-600 shrink-0">
              <Users className="h-5 w-5" />
            </div>
            <div className="min-w-0">
              <p className="text-xs text-muted truncate">Tổng thực tập sinh</p>
              <p className="text-2xl font-bold text-foreground">{stats.total}</p>
              <p className="text-[11px] text-muted truncate">Được phân công</p>
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-4 flex items-center gap-3.5">
            <div className="p-2.5 rounded-xl bg-amber-500/10 text-amber-600 shrink-0">
              <Clock className="h-5 w-5" />
            </div>
            <div className="min-w-0">
              <p className="text-xs text-muted truncate">Chờ đánh giá</p>
              <p className="text-2xl font-bold text-amber-600">
                {stats.awaiting}
              </p>
              <p className="text-[11px] text-muted truncate">
                {stats.draft > 0
                  ? `Gồm ${stats.draft} bản nháp`
                  : "Chưa hoàn thành"}
              </p>
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-4 flex items-center gap-3.5">
            <div className="p-2.5 rounded-xl bg-emerald-500/10 text-emerald-600 shrink-0">
              <CheckCircle2 className="h-5 w-5" />
            </div>
            <div className="min-w-0">
              <p className="text-xs text-muted truncate">Đã đánh giá</p>
              <p className="text-2xl font-bold text-emerald-600">
                {stats.submitted}
              </p>
              <p className="text-[11px] text-muted truncate">Đã gửi phiếu</p>
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-4 flex items-center gap-3.5">
            <div className="p-2.5 rounded-xl bg-rose-500/10 text-rose-600 shrink-0">
              <AlertTriangle className="h-5 w-5" />
            </div>
            <div className="min-w-0">
              <p className="text-xs text-muted truncate">Quá hạn</p>
              <p className="text-2xl font-bold text-rose-600">
                {stats.overdue}
              </p>
              <p className="text-[11px] text-muted truncate">Cần xử lý ngay</p>
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Filter & Search Bar (Spec §5.3) */}
      <Card>
        <CardContent className="p-4 space-y-3">
          <div className="flex flex-col md:flex-row gap-3">
            <div className="relative flex-1 min-w-0">
              <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={searchTerm}
                onChange={(e) => {
                  setSearchTerm(e.target.value);
                  setCurrentPage(1);
                }}
                placeholder="Tìm theo tên ứng viên, email, nhóm hoặc đề tài..."
                className="w-full rounded-lg border border-border bg-background pl-9 pr-3 py-2 text-sm text-foreground outline-none focus:border-primary"
              />
            </div>

            {batchOptions.length > 0 && (
              <select
                aria-label="Lọc theo đợt thực tập"
                value={batchFilter}
                onChange={(e) => {
                  setBatchFilter(e.target.value);
                  setCurrentPage(1);
                }}
                className="rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary md:w-64"
              >
                <option value="">Tất cả đợt thực tập</option>
                {batchOptions.map((b) => (
                  <option key={b.batchId} value={b.batchId}>
                    {b.batchName}
                  </option>
                ))}
              </select>
            )}

            <select
              aria-label="Sắp xếp thực tập sinh"
              value={sortBy}
              onChange={(e) => {
                setSortBy(e.target.value as typeof sortBy);
                setCurrentPage(1);
              }}
              className="rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary md:w-52"
            >
              <option value="name_asc">Tên A → Z</option>
              <option value="name_desc">Tên Z → A</option>
              <option value="score_desc">Điểm đánh giá cao nhất</option>
              <option value="due_asc">Hạn đánh giá gần nhất</option>
            </select>

            {hasActiveFilter && (
              <Button
                variant="outline"
                size="sm"
                leftIcon={<X className="h-3.5 w-3.5" />}
                onClick={resetFilters}
              >
                Xóa bộ lọc
              </Button>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {(
              [
                { key: "ALL", label: `Tất cả (${stats.total})` },
                { key: "PENDING", label: `Chưa tạo (${stats.pendingOnly})` },
                { key: "DRAFT", label: `Bản nháp (${stats.draft})` },
                { key: "SUBMITTED", label: `Đã đánh giá (${stats.submitted})` },
                { key: "OVERDUE", label: `Quá hạn (${stats.overdue})` },
              ] as const
            ).map((pill) => {
              const active = statusFilter === pill.key;
              return (
                <button
                  key={pill.key}
                  type="button"
                  onClick={() => {
                    setStatusFilter(pill.key);
                    setCurrentPage(1);
                  }}
                  className={`rounded-full px-3 py-1 text-xs font-medium border transition-colors whitespace-nowrap ${
                    active
                      ? "bg-primary text-white border-primary"
                      : "bg-surface text-muted border-border hover:text-foreground"
                  }`}
                >
                  {pill.label}
                </button>
              );
            })}
          </div>
        </CardContent>
      </Card>

      {/* Main Data Table (Spec §5.1 & §5.2) */}
      {isLoading ? (
        <div className="flex items-center justify-center py-12 gap-2 text-sm text-muted">
          <Loader2 className="h-5 w-5 animate-spin text-primary" />
          Đang tải danh sách thực tập sinh IOC...
        </div>
      ) : isError ? (
        <Card>
          <CardContent className="py-10 text-center space-y-3">
            <p className="text-sm text-rose-600">
              Không thể tải danh sách thực tập sinh.
            </p>
            <Button
              size="sm"
              variant="outline"
              onClick={() => void refetch()}
            >
              Thử lại
            </Button>
          </CardContent>
        </Card>
      ) : (
        <Card>
          <CardContent className="p-0">
            <div className="overflow-x-auto">
              <table className="w-full min-w-[920px] text-sm text-left">
                <thead className="bg-surface/80 border-b border-border text-xs uppercase text-muted">
                  <tr>
                    <th className="px-4 py-3 font-semibold whitespace-nowrap">
                      Thực tập sinh
                    </th>
                    <th className="px-4 py-3 font-semibold whitespace-nowrap">
                      Bộ phận / Đề tài
                    </th>
                    <th className="px-4 py-3 font-semibold whitespace-nowrap">
                      Thời gian thực tập
                    </th>
                    <th className="px-4 py-3 font-semibold whitespace-nowrap">
                      Tiến độ / IOC
                    </th>
                    <th className="px-4 py-3 font-semibold whitespace-nowrap">
                      Trạng thái phiếu
                    </th>
                    <th className="px-4 py-3 font-semibold whitespace-nowrap">
                      Điểm đánh giá
                    </th>
                    <th className="px-4 py-3 font-semibold text-right whitespace-nowrap">
                      Thao tác
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {pagedStudents.length === 0 ? (
                    <tr>
                      <td
                        colSpan={7}
                        className="px-4 py-10 text-center text-sm text-muted"
                      >
                        {students.length === 0
                          ? "Chưa có thực tập sinh IOC nào được phân công cho bạn."
                          : "Không tìm thấy thực tập sinh phù hợp với bộ lọc hiện tại."}
                      </td>
                    </tr>
                  ) : (
                    pagedStudents.map((student) => {
                      const isSubmitted =
                        student.evaluationStatus === "SUBMITTED";
                      const isDraft = student.evaluationStatus === "DRAFT";
                      const evalAvg = student.evaluationAverageScore;
                      const evalFive =
                        evalAvg != null ? scoreToFiveScale(evalAvg) : null;
                      return (
                        <tr
                          key={student.internshipId}
                          className="hover:bg-surface/60 transition-colors"
                        >
                          <td className="px-4 py-3 max-w-[210px]">
                            <div
                              className="font-semibold text-foreground truncate"
                              title={student.fullName}
                            >
                              {student.fullName}
                            </div>
                            <div
                              className="text-xs text-muted truncate"
                              title={student.email || student.batchId}
                            >
                              {student.email || student.batchId}
                            </div>
                          </td>

                          <td className="px-4 py-3 max-w-[220px]">
                            <div
                              className="font-medium text-foreground truncate"
                              title={student.groupName || student.batchName}
                            >
                              {student.groupName || student.batchName}
                            </div>
                            <div
                              className="text-xs text-muted truncate"
                              title={student.topicName || student.batchName}
                            >
                              {student.topicName || student.batchName}
                            </div>
                          </td>

                          <td className="px-4 py-3 max-w-[190px]">
                            <div
                              className="text-xs font-medium text-foreground truncate"
                              title={student.batchName}
                            >
                              {student.batchName}
                            </div>
                            <div
                              className="text-xs text-muted truncate"
                              title={formatDateRange(
                                student.startDate,
                                student.endDate
                              )}
                            >
                              {formatDateRange(
                                student.startDate,
                                student.endDate
                              )}
                            </div>
                          </td>

                          <td className="px-4 py-3 whitespace-nowrap">
                            <div className="text-xs font-medium text-foreground">
                              {student.acceptedTasks}/{student.totalTasks} task (
                              {student.progressPercent}%)
                            </div>
                            <div className="text-xs text-muted">
                              IOC:{" "}
                              {student.finalScore != null
                                ? `${Number(student.finalScore)}/${
                                    Number(student.finalScore) > 10 ? 100 : 10
                                  }`
                                : "Đang thực tập"}
                            </div>
                          </td>

                          <td className="px-4 py-3 whitespace-nowrap">
                            <div className="flex items-center gap-1.5">
                              {isSubmitted ? (
                                <Badge variant="verified">Đã đánh giá</Badge>
                              ) : isDraft ? (
                                <Badge variant="warning">Bản nháp</Badge>
                              ) : (
                                <Badge variant="self">Chờ đánh giá</Badge>
                              )}
                              {student.overdue && (
                                <Badge variant="danger">Quá hạn</Badge>
                              )}
                            </div>
                          </td>

                          <td className="px-4 py-3 whitespace-nowrap">
                            {evalAvg != null && evalFive != null ? (
                              <div>
                                <span className="font-semibold text-foreground">
                                  {evalFive.toFixed(2)}/5
                                </span>
                                <span className="text-xs text-muted ml-1">
                                  ({evalAvg}/100)
                                </span>
                              </div>
                            ) : (
                              <span className="text-muted">—</span>
                            )}
                          </td>

                          <td className="px-4 py-3 text-right whitespace-nowrap">
                            <div className="inline-flex items-center justify-end gap-2">
                              <Button
                                variant="outline"
                                size="sm"
                                leftIcon={<Eye className="h-3.5 w-3.5" />}
                                onClick={() => setSelectedStudent(student)}
                              >
                                Chi tiết
                              </Button>
                              <Button
                                variant={isSubmitted ? "outline" : "primary"}
                                size="sm"
                                leftIcon={
                                  <ClipboardCheck className="h-3.5 w-3.5" />
                                }
                                onClick={() =>
                                  navigate(buildStudentEvalLink(student))
                                }
                              >
                                {isSubmitted
                                  ? "Xem phiếu"
                                  : isDraft
                                  ? "Tiếp tục"
                                  : "Đánh giá"}
                              </Button>
                            </div>
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>

            {filteredStudents.length > 0 && (
              <div className="px-4 py-3 border-t border-border flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs text-muted">
                <span>
                  Hiển thị {(safePage - 1) * PAGE_SIZE + 1}–
                  {Math.min(safePage * PAGE_SIZE, filteredStudents.length)}{" "}
                  trong tổng số {filteredStudents.length} thực tập sinh
                </span>
                {totalPages > 1 && (
                  <div className="flex items-center gap-1.5">
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={safePage <= 1}
                      onClick={() => setCurrentPage((p) => Math.max(1, p - 1))}
                    >
                      Trước
                    </Button>
                    <span className="px-2 font-medium text-foreground">
                      Trang {safePage} / {totalPages}
                    </span>
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={safePage >= totalPages}
                      onClick={() =>
                        setCurrentPage((p) => Math.min(totalPages, p + 1))
                      }
                    >
                      Sau
                    </Button>
                  </div>
                )}
              </div>
            )}
          </CardContent>
        </Card>
      )}

      {/* Intern Detail Modal (Spec §6 & §10) */}
      <Dialog
        open={Boolean(selectedStudent)}
        onOpenChange={(open) => !open && setSelectedStudent(null)}
      >
        <DialogContent className="max-w-3xl max-h-[85vh] overflow-y-auto">
          {selectedStudent && (
            <>
              <DialogHeader>
                <div className="flex flex-wrap items-center justify-between gap-2 pr-6">
                  <div>
                    <DialogTitle className="text-xl">
                      {selectedStudent.fullName}
                    </DialogTitle>
                    <DialogDescription className="mt-1">
                      {selectedStudent.email || selectedStudent.userId} •{" "}
                      {selectedStudent.batchName}
                    </DialogDescription>
                  </div>
                  <div className="flex items-center gap-2">
                    {selectedStudent.evaluationStatus === "SUBMITTED" ? (
                      <Badge variant="verified">Đã đánh giá</Badge>
                    ) : selectedStudent.evaluationStatus === "DRAFT" ? (
                      <Badge variant="warning">Bản nháp</Badge>
                    ) : (
                      <Badge variant="self">Chờ đánh giá</Badge>
                    )}
                    {selectedStudent.overdue && (
                      <Badge variant="danger">Quá hạn</Badge>
                    )}
                  </div>
                </div>
              </DialogHeader>

              <div className="space-y-5 pt-2 text-sm">
                {/* Metadata grid */}
                <div className="grid sm:grid-cols-2 gap-3 rounded-xl border border-border bg-surface/60 p-4">
                  <div className="flex items-start gap-2.5">
                    <FolderKanban className="h-4 w-4 text-muted mt-0.5 shrink-0" />
                    <div className="min-w-0">
                      <p className="text-xs text-muted">Bộ phận / Đề tài</p>
                      <p className="font-medium text-foreground">
                        {selectedStudent.groupName || "Chưa cập nhật"}
                      </p>
                      {selectedStudent.topicName && (
                        <p className="text-xs text-muted mt-0.5">
                          {selectedStudent.topicName}
                        </p>
                      )}
                    </div>
                  </div>

                  <div className="flex items-start gap-2.5">
                    <CalendarDays className="h-4 w-4 text-muted mt-0.5 shrink-0" />
                    <div>
                      <p className="text-xs text-muted">Thời gian &amp; IOC</p>
                      <p className="font-medium text-foreground">
                        {formatDateRange(
                          selectedStudent.startDate,
                          selectedStudent.endDate
                        )}
                      </p>
                      <p className="text-xs text-muted mt-0.5">
                        Tiến độ: {selectedStudent.acceptedTasks}/
                        {selectedStudent.totalTasks} task • Điểm IOC:{" "}
                        {selectedStudent.finalScore != null
                          ? `${Number(selectedStudent.finalScore)}/${
                              Number(selectedStudent.finalScore) > 10 ? 100 : 10
                            }`
                          : "Chưa tổng kết"}
                      </p>
                    </div>
                  </div>
                </div>

                {/* Live candidate skills & accepted tasks */}
                <div className="space-y-3 rounded-xl border border-border p-4">
                  <h3 className="font-semibold text-foreground text-sm">
                    Năng lực hiện có &amp; Task đã nghiệm thu
                  </h3>
                  {summaryLoading ? (
                    <div className="text-xs text-muted flex items-center gap-2">
                      <Loader2 className="h-3.5 w-3.5 animate-spin" />
                      Đang tải dữ liệu ứng viên...
                    </div>
                  ) : (
                    <>
                      <div className="flex flex-wrap gap-1.5">
                        {selectedSummary?.skills &&
                        selectedSummary.skills.length > 0 ? (
                          selectedSummary.skills.map((sk) => (
                            <Badge key={sk.skillId} variant="outline" size="sm">
                              {sk.skillName}
                              {sk.verifiedScore != null
                                ? ` • ${sk.verifiedScore}/100`
                                : ""}
                              {sk.level ? ` (${sk.level})` : ""}
                            </Badge>
                          ))
                        ) : (
                          <span className="text-xs text-muted">
                            Chưa có dữ liệu điểm kỹ năng
                          </span>
                        )}
                      </div>

                      {selectedSummary?.internshipTasks &&
                      selectedSummary.internshipTasks.length > 0 ? (
                        <ul className="list-disc list-inside text-xs text-muted space-y-1">
                          {selectedSummary.internshipTasks.map((t, idx) => (
                            <li key={idx}>
                              {t.title} —{" "}
                              <strong className="text-foreground">
                                {t.acceptedScore}đ
                              </strong>
                            </li>
                          ))}
                        </ul>
                      ) : (
                        <p className="text-xs text-muted">
                          Chưa có task nghiệm thu.
                        </p>
                      )}
                    </>
                  )}
                </div>

                {/* Evaluation history for this student (Spec §10) */}
                <div className="space-y-3 rounded-xl border border-border p-4">
                  <div className="flex items-center justify-between gap-2">
                    <h3 className="font-semibold text-foreground text-sm flex items-center gap-2">
                      <Award className="h-4 w-4 text-primary" />
                      Lịch sử phiếu đánh giá ({selectedEvaluations.length})
                    </h3>
                    <Button
                      variant="primary"
                      size="sm"
                      leftIcon={<Plus className="h-3.5 w-3.5" />}
                      onClick={() => {
                        const target = selectedStudent;
                        setSelectedStudent(null);
                        navigate(buildStudentEvalLink(target, true));
                      }}
                    >
                      Tạo phiếu mới (kỳ mới)
                    </Button>
                  </div>

                  {evalHistoryLoading ? (
                    <div className="text-xs text-muted flex items-center gap-2">
                      <Loader2 className="h-3.5 w-3.5 animate-spin" />
                      Đang tải lịch sử phiếu đánh giá...
                    </div>
                  ) : selectedEvaluations.length === 0 ? (
                    <p className="text-xs text-muted py-2">
                      Chưa có phiếu đánh giá nào được tạo cho học viên này.
                    </p>
                  ) : (
                    <div className="space-y-2.5">
                      {selectedEvaluations.map((ev) => {
                        const avgFive =
                          ev.averageScore != null
                            ? scoreToFiveScale(ev.averageScore)
                            : null;
                        const level =
                          ev.averageScore != null
                            ? FIVE_SCALE_LABELS[
                                scoreToFiveLevel(ev.averageScore)
                              ]
                            : null;
                        return (
                          <div
                            key={ev.id}
                            className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 rounded-lg border border-border bg-surface/50 p-3"
                          >
                            <div className="min-w-0 space-y-1">
                              <div className="flex flex-wrap items-center gap-2">
                                <span className="font-medium text-foreground">
                                  {ev.templateName || "Phiếu đánh giá"}
                                </span>
                                {ev.periodLabel && (
                                  <Badge variant="outline" size="sm">
                                    {ev.periodLabel}
                                  </Badge>
                                )}
                                <Badge
                                  variant={
                                    ev.status === "SUBMITTED"
                                      ? "verified"
                                      : "warning"
                                  }
                                  size="sm"
                                >
                                  {ev.status === "SUBMITTED"
                                    ? "Đã gửi"
                                    : "Bản nháp"}
                                </Badge>
                              </div>
                              <p className="text-xs text-muted">
                                {ev.submittedAt
                                  ? `Gửi lúc: ${new Date(
                                      ev.submittedAt
                                    ).toLocaleString("vi-VN")}`
                                  : `Tạo lúc: ${new Date(
                                      ev.createdAt
                                    ).toLocaleString("vi-VN")}`}
                                {ev.averageScore != null && avgFive != null
                                  ? ` • Điểm TB: ${avgFive.toFixed(2)}/5 (${
                                      ev.averageScore
                                    }/100${level ? ` - ${level}` : ""})`
                                  : ""}
                              </p>
                              {ev.overallComment && (
                                <p className="text-xs text-foreground line-clamp-2">
                                  “{ev.overallComment}”
                                </p>
                              )}
                            </div>
                            <Button
                              variant="outline"
                              size="sm"
                              onClick={() => {
                                setSelectedStudent(null);
                                navigate(`/mentor/evaluations/${ev.id}`);
                              }}
                            >
                              {ev.status === "SUBMITTED"
                                ? "Xem chi tiết"
                                : "Tiếp tục sửa"}
                            </Button>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>

                {/* Lộ trình học bổ sung LMS */}
                <div className="space-y-3 border-t border-border pt-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h4 className="text-sm font-semibold text-foreground flex items-center gap-2">
                      <BookOpen className="h-4 w-4 text-primary" />
                      Lộ trình học bổ sung LMS
                    </h4>
                    {selectedLearningPath && (
                      <div className="flex flex-wrap items-center gap-2 text-xs">
                        <Badge variant="outline" size="sm">
                          Mục tiêu: {selectedLearningPath.targetName}
                        </Badge>
                        <Badge
                          variant={
                            selectedLearningPath.completionPercentage >= 80
                              ? "verified"
                              : "warning"
                          }
                          size="sm"
                        >
                          Tiến độ: {selectedLearningPath.completedSteps}/
                          {selectedLearningPath.totalSteps} bước (
                          {Math.round(selectedLearningPath.completionPercentage)}
                          %)
                        </Badge>
                      </div>
                    )}
                  </div>

                  {learningPathLoading ? (
                    <div className="flex items-center gap-2 text-xs text-muted py-2">
                      <Loader2 className="h-3.5 w-3.5 animate-spin" />
                      Đang tải lộ trình học bổ sung...
                    </div>
                  ) : learningPathError || !selectedLearningPath ? (
                    <p className="text-xs text-muted">
                      Thực tập sinh chưa có lộ trình học bổ sung nào đang hoạt
                      động trên LMS.
                    </p>
                  ) : (
                    <div className="space-y-2.5">
                      <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 text-xs">
                        <div className="rounded-lg border border-border bg-surface/50 p-2.5">
                          <span className="text-muted block">
                            Sẵn sàng hiện tại
                          </span>
                          <span className="font-semibold text-foreground text-sm">
                            {Math.round(selectedLearningPath.currentReadiness)}%
                          </span>
                        </div>
                        <div className="rounded-lg border border-border bg-surface/50 p-2.5">
                          <span className="text-muted block">
                            Sẵn sàng ban đầu
                          </span>
                          <span className="font-semibold text-foreground text-sm">
                            {Math.round(selectedLearningPath.readinessAtStart)}%
                          </span>
                        </div>
                        <div className="rounded-lg border border-border bg-surface/50 p-2.5">
                          <span className="text-muted block">Tăng trưởng</span>
                          <span className="font-semibold text-success text-sm">
                            {selectedLearningPath.readinessGrowth >= 0 ? "+" : ""}
                            {Math.round(selectedLearningPath.readinessGrowth)}%
                          </span>
                        </div>
                      </div>

                      {selectedLearningPath.steps.length === 0 ? (
                        <p className="text-xs text-muted">
                          Lộ trình chưa có bước học cụ thể.
                        </p>
                      ) : (
                        <div className="space-y-2">
                          {selectedLearningPath.steps.map((step) => (
                            <div
                              key={step.id}
                              className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 rounded-lg border border-border bg-surface/40 p-2.5 text-xs"
                            >
                              <div className="min-w-0 space-y-0.5">
                                <div className="flex flex-wrap items-center gap-1.5">
                                  <span className="font-semibold text-foreground">
                                    #{step.stepOrder}. {step.courseName}
                                  </span>
                                  <Badge variant="outline" size="sm">
                                    {step.skillName}
                                  </Badge>
                                </div>
                                <p className="text-muted">
                                  Điểm hiện tại: {step.currentScore}/
                                  {step.requiredScore}
                                  {step.progress != null
                                    ? ` • Hoàn thành khóa: ${Math.round(step.progress)}%`
                                    : ""}
                                </p>
                              </div>
                              <Badge
                                variant={
                                  step.status === "DONE"
                                    ? "verified"
                                    : step.status === "DOING"
                                      ? "warning"
                                      : "outline"
                                }
                                size="sm"
                                className="shrink-0"
                              >
                                {step.status === "DONE"
                                  ? "Hoàn thành"
                                  : step.status === "DOING"
                                    ? "Đang học"
                                    : "Chưa học"}
                              </Badge>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  )}
                </div>
              </div>
            </>
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
}
