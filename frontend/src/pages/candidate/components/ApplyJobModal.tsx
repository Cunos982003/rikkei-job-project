import React, { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { Send, Briefcase, Building2, FileText, CheckCircle2, User, AlertCircle } from "lucide-react";
import { Modal } from "../../../components/common/Modal";
import { Button } from "../../../components/common/Button";
import { useAuthStore } from "../../../store/useAuthStore";
import { getMyCVs, type CV } from "../../../api/endpoints/profile.api";
import type { JobPostingItem } from "../../../api/endpoints/jobs.api";

interface ApplyJobModalProps {
  isOpen: boolean;
  job: JobPostingItem | null;
  isSubmitting: boolean;
  onClose: () => void;
  onSubmit: (jobId: string, coverLetter: string, cvId?: string) => void;
}

interface ApplyJobModalContentProps {
  isOpen: boolean;
  job: JobPostingItem;
  isSubmitting: boolean;
  onClose: () => void;
  onSubmit: (jobId: string, coverLetter: string, cvId?: string) => void;
}

const ApplyJobModalContent: React.FC<ApplyJobModalContentProps> = ({
  isOpen,
  job,
  isSubmitting,
  onClose,
  onSubmit,
}) => {
  const { user } = useAuthStore();
  const [coverLetter, setCoverLetter] = useState("");
  const [selectedCvId, setSelectedCvId] = useState<string>("");

  const { data: cvsRes, isLoading: isLoadingCvs } = useQuery({
    queryKey: ["candidate", "my-cvs", "apply-modal"],
    queryFn: () => getMyCVs(),
    enabled: isOpen,
  });

  const cvs: CV[] = useMemo(() => {
    const raw = (cvsRes as { data?: CV[] } | undefined)?.data;
    return Array.isArray(raw) ? raw : [];
  }, [cvsRes]);

  const readyCvs = useMemo(() => cvs.filter((cv) => Boolean(cv.pdfUrl)), [cvs]);

  useEffect(() => {
    if (!selectedCvId && readyCvs.length > 0) {
      setSelectedCvId(readyCvs[0].id);
    }
  }, [readyCvs, selectedCvId]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSubmit(job.id, coverLetter.trim(), selectedCvId || undefined);
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Nộp đơn ứng tuyển"
      description={`${job.title} · ${job.companyName}`}
      size="md"
      footer={
        <div className="flex items-center justify-end gap-2 w-full">
          <Button
            variant="outline"
            size="sm"
            onClick={onClose}
            disabled={isSubmitting}
            type="button"
          >
            Hủy
          </Button>
          <Button
            variant="primary"
            size="sm"
            isLoading={isSubmitting}
            onClick={handleSubmit}
            leftIcon={<Send className="h-4 w-4" />}
            type="button"
          >
            Xác nhận nộp đơn
          </Button>
        </div>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        {/* 1. Job info summary */}
        <div className="p-3 rounded-xl bg-slate-50 border border-slate-200 text-xs space-y-1">
          <p className="font-bold text-foreground flex items-center gap-1.5">
            <Briefcase className="h-3.5 w-3.5 text-primary" />
            {job.title}
          </p>
          <p className="text-muted flex items-center gap-1.5">
            <Building2 className="h-3 w-3" />
            {job.companyName} · {job.location}
          </p>
        </div>

        {/* 2. Synced LMS Profile & CV snapshot info */}
        <div className="p-3 rounded-xl bg-blue-50/70 border border-blue-200 text-xs space-y-2">
          <div className="flex items-center justify-between">
            <span className="font-bold text-blue-900 flex items-center gap-1.5">
              <User className="h-3.5 w-3.5 text-blue-700" />
              <span>Hồ sơ ứng viên từ Rikkei LMS</span>
            </span>
            <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-blue-100 text-blue-800 flex items-center gap-1">
              <CheckCircle2 className="h-3 w-3 text-blue-600" />
              Đã đồng bộ
            </span>
          </div>

          <div className="grid grid-cols-2 gap-2 text-[11px] text-blue-900 bg-white/70 p-2 rounded-lg border border-blue-100">
            <div>
              <span className="text-muted block">Họ và tên:</span>
              <strong className="text-foreground">{user?.fullName || "Ứng viên Rikkei"}</strong>
            </div>
            <div>
              <span className="text-muted block">Email liên hệ:</span>
              <strong className="text-foreground truncate block">{user?.email || "candidate@email.com"}</strong>
            </div>
          </div>

          <div className="flex items-start gap-2 pt-1 text-blue-800 text-[11px]">
            <FileText className="h-3.5 w-3.5 shrink-0 mt-0.5 text-blue-600" />
            <p className="leading-relaxed">
              Hệ thống sẽ lưu bản chụp PDF của CV bạn chọn tại thời điểm nộp để nhà tuyển dụng xem đúng phiên bản đã gửi.
            </p>
          </div>
        </div>

        {/* 2b. CV Selector */}
        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label htmlFor="apply-cv-select" className="block text-xs font-semibold text-foreground">
              Chọn CV đính kèm
            </label>
            <Link
              to="/candidate/cv"
              onClick={onClose}
              className="text-[11px] font-medium text-primary hover:underline"
            >
              Quản lý CV của tôi
            </Link>
          </div>
          {isLoadingCvs ? (
            <div className="text-xs text-muted py-2">Đang tải danh sách CV...</div>
          ) : readyCvs.length > 0 ? (
            <select
              id="apply-cv-select"
              value={selectedCvId}
              onChange={(e) => setSelectedCvId(e.target.value)}
              className="w-full border border-border rounded-xl px-3 py-2 text-xs text-foreground bg-surface focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
            >
              {readyCvs.map((cv) => (
                <option key={cv.id} value={cv.id}>
                  {cv.title}
                  {cv.targetPosition ? ` — ${cv.targetPosition}` : ""}
                </option>
              ))}
            </select>
          ) : (
            <div className="p-2.5 rounded-xl bg-amber-50 border border-amber-200 text-amber-800 text-[11px] flex items-start gap-2">
              <AlertCircle className="h-3.5 w-3.5 shrink-0 mt-0.5 text-amber-600" />
              <span>
                Bạn chưa có CV nào đã xuất PDF. Hệ thống sẽ dùng bản tóm tắt hồ sơ mặc định, hoặc bạn có thể vào{" "}
                <Link to="/candidate/cv" onClick={onClose} className="font-semibold underline">
                  CV của tôi
                </Link>{" "}
                để tạo &amp; xuất PDF trước khi nộp.
              </span>
            </div>
          )}
        </div>

        {/* 3. Optional Cover letter */}
        <div>
          <label htmlFor="apply-cover-letter" className="block text-xs font-semibold text-foreground mb-1.5">
            Thư giới thiệu / Lời nhắn cho nhà tuyển dụng <span className="text-muted font-normal">(tuỳ chọn)</span>
          </label>
          <textarea
            id="apply-cover-letter"
            className="w-full border border-border rounded-xl px-3 py-2.5 text-xs text-foreground bg-surface resize-none focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all placeholder:text-muted"
            rows={4}
            maxLength={1000}
            placeholder="Chia sẻ ngắn gọn về kinh nghiệm, thế mạnh kỹ năng và mong muốn của bạn với vị trí này..."
            value={coverLetter}
            onChange={(e) => setCoverLetter(e.target.value)}
          />
          <div className="flex items-center justify-between text-[11px] text-muted mt-1">
            <span>Tối đa 1000 ký tự</span>
            <span className={coverLetter.length >= 950 ? "text-amber-600 font-semibold" : ""}>
              {coverLetter.length}/1000 ký tự
            </span>
          </div>
        </div>
      </form>
    </Modal>
  );
};

export const ApplyJobModal: React.FC<ApplyJobModalProps> = ({
  isOpen,
  job,
  isSubmitting,
  onClose,
  onSubmit,
}) => {
  if (!isOpen || !job) return null;

  return (
    <ApplyJobModalContent
      key={job.id}
      isOpen={isOpen}
      job={job}
      isSubmitting={isSubmitting}
      onClose={onClose}
      onSubmit={onSubmit}
    />
  );
};
