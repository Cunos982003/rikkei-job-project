import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "../../store/useAuthStore";
import { Card, CardHeader, CardTitle, CardDescription, CardContent } from "../../components/common/Card";
import { Badge } from "../../components/common/Badge";
import { Button } from "../../components/common/Button";
import { Users, ClipboardCheck, ArrowRight, Loader2 } from "lucide-react";
import { evaluationApi, type MentorStudentItemDto } from "../../api/endpoints/evaluation.api";

function buildStudentEvalLink(student: MentorStudentItemDto): string {
  if (student.evaluationId) {
    return `/mentor/evaluations/${student.evaluationId}`;
  }
  const params = new URLSearchParams({
    context: "INTERNSHIP",
    userId: student.userId,
    batchId: student.batchId,
    candidateName: student.fullName,
    label: student.batchName,
  });
  return `/mentor/evaluations/create?${params.toString()}`;
}

export function MentorStudentsPage() {
  const navigate = useNavigate();
  const { user } = useAuthStore();

  const { data: students = [], isLoading, isError, refetch } = useQuery({
    queryKey: ["mentor-students"],
    queryFn: () => evaluationApi.getMentorStudents(),
  });

  const pendingCount = students.filter((s) => s.evaluationStatus !== "SUBMITTED").length;
  const submittedCount = students.filter((s) => s.evaluationStatus === "SUBMITTED").length;

  return (
    <div className="space-y-6">
      <div className="pb-4 border-b border-border flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-foreground">Thực tập sinh IOC &amp; Đánh giá năng lực</h1>
          <p className="text-xs text-muted mt-1">
            Mentor: <strong className="text-foreground">{user?.fullName}</strong> • Quản lý học viên thực tập và điền phiếu đánh giá năng lực
          </p>
        </div>
        <Button variant="outline" size="sm" onClick={() => navigate("/mentor/evaluations")}>
          Danh sách cần đánh giá
        </Button>
      </div>

      {isLoading ? (
        <div className="flex items-center justify-center py-12 gap-2 text-sm text-muted">
          <Loader2 className="h-5 w-5 animate-spin text-primary" />
          Đang tải danh sách thực tập sinh IOC...
        </div>
      ) : isError ? (
        <Card>
          <CardContent className="py-10 text-center space-y-3">
            <p className="text-sm text-rose-600">Không thể tải danh sách thực tập sinh.</p>
            <Button size="sm" variant="outline" onClick={() => void refetch()}>
              Thử lại
            </Button>
          </CardContent>
        </Card>
      ) : (
        <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-5">
          {students.map((student) => {
            const isSubmitted = student.evaluationStatus === "SUBMITTED";
            const isDraft = student.evaluationStatus === "DRAFT";
            return (
              <Card key={student.internshipId} hoverable>
                <CardHeader>
                  <div className="flex items-center justify-between gap-2">
                    <CardTitle className="text-base truncate" title={student.fullName}>
                      {student.fullName}
                    </CardTitle>
                    <Badge variant={isSubmitted ? "verified" : isDraft ? "warning" : "self"}>
                      {isSubmitted ? "Đã gửi đánh giá" : isDraft ? "Đang nhập nháp" : "Thực tập sinh IOC"}
                    </Badge>
                  </div>
                  <CardDescription className="truncate" title={student.topicName || student.batchName}>
                    {student.batchName}
                    {student.topicName ? ` • ${student.topicName}` : ""}
                  </CardDescription>
                </CardHeader>
                <CardContent className="space-y-4">
                  <div className="space-y-1 text-xs">
                    {student.finalScore != null && (
                      <div className="flex justify-between pb-1">
                        <span className="text-muted">Điểm tổng kết IOC (lms-pm):</span>
                        <span className="font-semibold text-foreground">
                          {Number(student.finalScore)}/{Number(student.finalScore) > 10 ? 100 : 10}
                        </span>
                      </div>
                    )}
                    <div className="flex justify-between">
                      <span className="text-muted">Tiến độ task nghiệm thu:</span>
                      <span className={`font-semibold ${student.progressPercent === 100 ? "text-success" : "text-foreground"}`}>
                        {student.acceptedTasks}/{student.totalTasks} task ({student.progressPercent}%)
                      </span>
                    </div>
                    <div className="h-1.5 w-full bg-slate-100 rounded-full overflow-hidden">
                      <div
                        className={`h-full rounded-full ${student.progressPercent === 100 ? "bg-success" : "bg-primary"}`}
                        style={{ width: `${student.progressPercent}%` }}
                      />
                    </div>
                  </div>

                  {isSubmitted ? (
                    <Button
                      variant="outline"
                      size="sm"
                      className="w-full"
                      rightIcon={<ArrowRight className="h-4 w-4" />}
                      onClick={() => navigate(buildStudentEvalLink(student))}
                    >
                      Xem lại phiếu đã gửi
                    </Button>
                  ) : (
                    <Button
                      variant="primary"
                      size="sm"
                      className="w-full"
                      leftIcon={<ClipboardCheck className="h-4 w-4" />}
                      onClick={() => navigate(buildStudentEvalLink(student))}
                    >
                      {isDraft ? "Tiếp tục điền phiếu Mentor" : "Điền phiếu đánh giá Mentor"}
                    </Button>
                  )}
                </CardContent>
              </Card>
            );
          })}

          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <Users className="h-5 w-5 text-muted" />
                <span>Thống kê đợt IOC</span>
              </CardTitle>
              <CardDescription>Tổng quan nhiệm vụ hướng dẫn</CardDescription>
            </CardHeader>
            <CardContent className="space-y-2 text-xs">
              <div className="flex justify-between py-1 border-b border-border-subtle">
                <span className="text-muted">Tổng số thực tập sinh:</span>
                <strong className="text-foreground">{students.length} học viên</strong>
              </div>
              <div className="flex justify-between py-1 border-b border-border-subtle">
                <span className="text-muted">Phiếu đánh giá chờ hoàn thành:</span>
                <strong className="text-warning">{pendingCount} phiếu</strong>
              </div>
              <div className="flex justify-between py-1">
                <span className="text-muted">Phiếu đã gửi (không thể sửa):</span>
                <strong className="text-success">{submittedCount} phiếu</strong>
              </div>
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
}
