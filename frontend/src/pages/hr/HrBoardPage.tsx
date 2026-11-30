import { useParams, useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { KanbanBoard } from "@/components/kanban/KanbanBoard";
import { recruitmentApi, type BoardResponse } from "@/api/endpoints/recruitment.api";
import { useAuthStore } from "@/store/useAuthStore";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import { ArrowLeft, Briefcase } from "lucide-react";

export function HrBoardPage() {
  const { jobId } = useParams<{ jobId: string }>();
  const navigate = useNavigate();
  const { user } = useAuthStore();
  const isStaff = user?.role === "STAFF";

  const { data: boardResponse, isLoading, isError } = useQuery<BoardResponse>({
    queryKey: ["board", jobId],
    queryFn: () => recruitmentApi.getBoard(jobId!).then((res) => res.data!),
    enabled: !!jobId,
  });

  const handleBack = () => {
    navigate("/hr/jobs");
  };

  if (isLoading) {
    return (
      <div className="space-y-6 max-w-7xl mx-auto py-6">
        <div className="flex items-center gap-3">
          <Button variant="ghost" size="sm" onClick={handleBack} leftIcon={<ArrowLeft className="h-4 w-4" />}>
            Quay lại
          </Button>
          <Skeleton className="h-8 w-64" />
        </div>
        <Skeleton className="h-[600px] w-full rounded-xl border border-border" />
      </div>
    );
  }

  if (isError || !boardResponse) {
    return (
      <div className="max-w-7xl mx-auto py-12 text-center space-y-4">
        <div className="flex justify-center">
          <Button variant="ghost" size="sm" onClick={handleBack} leftIcon={<ArrowLeft className="h-4 w-4" />}>
            Quay lại danh sách job
          </Button>
        </div>
        <h2 className="text-xl font-semibold text-foreground">Không tìm thấy Kanban Board</h2>
        <p className="text-muted">Job không tồn tại hoặc bạn không có quyền truy cập.</p>
      </div>
    );
  }

  const jobTitle = boardResponse.jobTitle;

  return (
    <div className="space-y-6 max-w-7xl mx-auto pb-12 h-[calc(100vh-8rem)] flex flex-col">
      {/* Header */}
      <div className="flex items-center justify-between pb-4 border-b border-border flex-shrink-0">
        <div className="flex items-center gap-3">
          <Button variant="ghost" size="sm" onClick={handleBack} leftIcon={<ArrowLeft className="h-4 w-4" />}>
            Quay lại
          </Button>
          <div className="h-6 w-px bg-border hidden sm:block" />
          <div>
            <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
              <Briefcase className="h-5 w-5 text-primary" />
              {jobTitle}
            </h1>
            <p className="text-xs text-muted">Kanban Board - Quản lý quy trình tuyển dụng</p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {isStaff && (
            <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-amber-50 border border-amber-200 text-amber-800 text-xs font-medium">
              <span className="w-1.5 h-1.5 rounded-full bg-amber-500" />
              Chế độ xem (STAFF - Read-only)
            </span>
          )}
        </div>
      </div>

      {/* Kanban Board */}
      <div className="flex-1 min-h-0">
        <KanbanBoard jobId={jobId!} isReadOnly={isStaff} />
      </div>
    </div>
  );
}