import { ClipboardCheck } from "lucide-react";
import { EvaluationTemplateManager } from "../../features/evaluation-templates/EvaluationTemplateManager";

export function StaffEvaluationTemplatesPage() {
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-gradient-to-r from-red-600 to-red-700 p-5 shadow-md">
        <div className="flex items-center gap-3">
          <div className="flex h-12 w-12 items-center justify-center rounded-lg bg-white/15">
            <ClipboardCheck className="h-7 w-7 text-white" />
          </div>
          <div>
            <h1 className="text-2xl font-bold text-white">Quản lý mẫu đánh giá năng lực</h1>
            <p className="mt-1 text-xs text-white/90">
              STAFF • Khởi tạo, chỉnh sửa và chuẩn hóa khung tiêu chí chấm điểm Thực tập IOC &amp; Phỏng vấn cho Mentor
            </p>
          </div>
        </div>
      </div>

      <EvaluationTemplateManager mode="STAFF" />
    </div>
  );
}

export default StaffEvaluationTemplatesPage;
