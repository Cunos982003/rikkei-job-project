import React, { useState } from "react";
import { toast } from "sonner";
import { evidenceApi, type ViolationTargetType } from "../../api/endpoints/evidence.api";
import { Button } from "./Button";
import { Modal } from "./Modal";
import { shouldToastInCatch } from "@/utils/jobSafety";

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const TARGET_TITLES: Record<ViolationTargetType, string> = {
  JOB_POSTING: "Báo cáo tin tuyển dụng vi phạm",
  COMPANY: "Báo cáo doanh nghiệp vi phạm",
  USER: "Báo cáo tài khoản / hồ sơ vi phạm",
};

interface ViolationReportModalProps {
  isOpen: boolean;
  onClose: () => void;
  targetType: ViolationTargetType;
  targetId: string;
  targetLabel?: string;
}

export const ViolationReportModal: React.FC<ViolationReportModalProps> = ({
  isOpen,
  onClose,
  targetType,
  targetId,
  targetLabel,
}) => {
  const [category, setCategory] = useState("MISLEADING_INFO");
  const [reason, setReason] = useState("");
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async () => {
    if (!reason.trim()) return;
    if (!UUID_REGEX.test(targetId)) {
      toast.error("Chỉ hỗ trợ báo cáo đối tượng thực từ hệ thống.");
      return;
    }
    try {
      setSubmitting(true);
      await evidenceApi.createViolationReport({
        targetType,
        targetId,
        targetLabel,
        category,
        reason: reason.trim(),
      });
      toast.success("Đã gửi báo cáo vi phạm tới quản trị viên. Cảm ơn phản hồi của bạn!");
      setReason("");
      onClose();
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể gửi báo cáo vi phạm lúc này.");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} title={TARGET_TITLES[targetType]} size="md">
      <div className="space-y-4">
        <p className="text-xs text-muted">
          Phản ánh nếu {targetLabel ? <strong className="text-foreground">{targetLabel}</strong> : "đối tượng này"} có dấu hiệu lừa đảo, sai sự thật hoặc vi phạm quy chế.
        </p>
        <div>
          <label className="mb-1.5 block text-xs font-semibold text-foreground">Phân loại vi phạm</label>
          <select
            value={category}
            onChange={(e) => setCategory(e.target.value)}
            className="w-full h-10 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
          >
            <option value="MISLEADING_INFO">Thông tin sai sự thật</option>
            <option value="SCAM">Có dấu hiệu lừa đảo / thu phí</option>
            <option value="SPAM">Nội dung rác / trùng lặp</option>
            <option value="INAPPROPRIATE">Nội dung không phù hợp</option>
            <option value="OTHER">Vi phạm khác</option>
          </select>
        </div>
        <div>
          <label className="mb-1.5 block text-xs font-semibold text-foreground">
            Chi tiết vi phạm <span className="text-rose-500">*</span>
          </label>
          <textarea
            rows={4}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="Mô tả cụ thể nội dung vi phạm..."
            className="w-full rounded-lg border border-border bg-background p-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
          />
        </div>
        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>
            Hủy
          </Button>
          <Button
            variant="danger"
            isLoading={submitting}
            disabled={!reason.trim()}
            onClick={() => void handleSubmit()}
          >
            Gửi báo cáo
          </Button>
        </div>
      </div>
    </Modal>
  );
};
