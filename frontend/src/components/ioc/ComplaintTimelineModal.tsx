import {
  AlertOctagon,
  AlertTriangle,
  ArrowRight,
  Building2,
  CheckCircle2,
  Clock,
  FileWarning,
  Layers,
  MessageSquareWarning,
  ShieldAlert,
  UserCheck,
  UserMinus,
  UserPlus,
} from "lucide-react";
import { Modal } from "../common/Modal";
import { Button } from "../common/Button";
import {
  COMPLAINT_STATUS_META,
  PROPOSED_ACTION_META,
  VIOLATION_META,
  type InternComplaintResponse,
} from "../../api/endpoints/internComplaints.api";
import { cn } from "../../utils/cn";

interface ComplaintTimelineModalProps {
  complaint: InternComplaintResponse | null;
  onClose: () => void;
}

const EVENT_TYPE_LABEL: Record<string, string> = {
  CREATED: "HR tạo đơn khiếu nại",
  STAFF_APPROVED_TO_MENTOR: "Staff duyệt đơn & chuyển Mentor",
  STAFF_REJECTED_COMPLAINT: "Staff từ chối đơn khiếu nại",
  MENTOR_PROPOSED_RESOLUTION: "Mentor gửi phương án xử lý",
  STAFF_REJECTED_RESOLUTION: "Staff từ chối phương án — yêu cầu Mentor làm lại",
  STAFF_APPROVED_AND_EXECUTED: "Staff phê duyệt & Thực thi thành công",
  EXECUTION_FAILED: "Lỗi kỹ thuật khi thực thi",
  EXECUTION_RETRIED_SUCCESS: "Thử thực thi lại thành công",
  CANCELLED: "Đơn khiếu nại đã được hủy",
};

const ROLE_BADGE_CLASS: Record<string, string> = {
  HR: "bg-sky-50 text-sky-700 border-sky-200",
  STAFF: "bg-indigo-50 text-indigo-700 border-indigo-200",
  ADMIN: "bg-purple-50 text-purple-700 border-purple-200",
  MENTOR: "bg-emerald-50 text-emerald-700 border-emerald-200",
  SYSTEM: "bg-slate-100 text-slate-600 border-slate-200",
};

function formatDateTime(value?: string | null): string {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

export function ComplaintTimelineModal({ complaint, onClose }: ComplaintTimelineModalProps) {
  if (!complaint) return null;

  const statusMeta = COMPLAINT_STATUS_META[complaint.status] ?? {
    label: complaint.status,
    badgeClass: "bg-slate-100 text-slate-700 border-slate-200",
  };
  const effectiveViolation = VIOLATION_META[complaint.effectiveViolationType] ?? VIOLATION_META.POLICY_VIOLATION;
  const originalViolation = VIOLATION_META[complaint.violationType] ?? VIOLATION_META.POLICY_VIOLATION;
  const proposedMeta = complaint.proposedAction ? PROPOSED_ACTION_META[complaint.proposedAction] : null;

  return (
    <Modal
      isOpen={Boolean(complaint)}
      onClose={onClose}
      size="xl"
      title={
        <div className="flex flex-wrap items-center gap-2">
          <ShieldAlert className="h-5 w-5 text-rose-600 shrink-0" />
          <span>Chi tiết & Lịch sử xử lý khiếu nại</span>
          <span className={cn("text-xs font-medium px-2.5 py-0.5 rounded-full border", statusMeta.badgeClass)}>
            {statusMeta.label}
          </span>
          {complaint.revisionRound > 0 && (
            <span className="text-xs font-medium px-2 py-0.5 rounded-full bg-slate-100 text-slate-700 border border-slate-200">
              Vòng xử lý #{complaint.revisionRound}
            </span>
          )}
        </div>
      }
      description={`Mã đơn: ${complaint.id} • Tạo lúc ${formatDateTime(complaint.createdAt)}`}
      footer={
        <Button variant="outline" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <div className="space-y-5">
        {/* Highlight banners for Revision Required or Execution Failed */}
        {complaint.status === "REVISION_REQUIRED" && (
          <div className="rounded-xl border border-orange-200 bg-orange-50/90 p-4 space-y-2">
            <div className="flex items-center gap-2 text-orange-900 font-semibold">
              <MessageSquareWarning className="h-4 w-4 shrink-0" />
              <span>Staff đã từ chối phương án Vòng #{complaint.revisionRound} — Yêu cầu Mentor đề xuất lại</span>
            </div>
            {complaint.staffRejectionReason && (
              <p className="text-sm text-orange-900">
                <span className="font-semibold">Lý do từ chối:</span> {complaint.staffRejectionReason}
              </p>
            )}
            {complaint.staffSuggestion && (
              <p className="text-sm text-orange-800 bg-white/70 rounded-lg px-3 py-2 border border-orange-200/80">
                <span className="font-semibold">Đề xuất từ Staff:</span> {complaint.staffSuggestion}
              </p>
            )}
          </div>
        )}

        {complaint.status === "EXECUTION_FAILED" && complaint.executionError && (
          <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 space-y-1">
            <div className="flex items-center gap-2 text-rose-800 font-semibold">
              <AlertOctagon className="h-4 w-4 shrink-0" />
              <span>Lỗi kỹ thuật khi thực thi phương án</span>
            </div>
            <p className="text-sm text-rose-700 break-words">{complaint.executionError}</p>
          </div>
        )}

        {complaint.status === "EXECUTED" && (
          <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 flex items-start gap-3">
            <CheckCircle2 className="h-5 w-5 text-emerald-600 shrink-0 mt-0.5" />
            <div className="space-y-1 text-sm text-emerald-900">
              <p className="font-semibold">
                Phương án đã được phê duyệt và thực thi vào lúc {formatDateTime(complaint.executedAt)}
              </p>
              <p className="text-emerald-800">
                Hệ thống đã đồng bộ trạng thái học viên sang JD, Thực tập IOC & Hồ sơ, đồng thời gửi 2 thông báo tới HR và Mentor.
              </p>
              {complaint.staffApprovalNote && (
                <p className="text-xs text-emerald-800 pt-1">
                  <span className="font-semibold">Ghi chú phê duyệt của Staff:</span> {complaint.staffApprovalNote}
                </p>
              )}
            </div>
          </div>
        )}

        {/* Core Context Grid */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 rounded-xl border border-border-subtle bg-slate-50/70 p-4">
          <div className="space-y-1">
            <p className="text-xs font-medium text-muted flex items-center gap-1.5">
              <Building2 className="h-3.5 w-3.5" /> Doanh nghiệp & JD Nội bộ
            </p>
            <p className="font-semibold text-foreground">{complaint.jobTitle}</p>
            <p className="text-xs text-muted">
              {complaint.companyName} • Người gửi HR: {complaint.hrName || "HR doanh nghiệp"}
            </p>
          </div>
          <div className="space-y-1">
            <p className="text-xs font-medium text-muted flex items-center gap-1.5">
              <Layers className="h-3.5 w-3.5" /> Đợt thực tập IOC
            </p>
            <p className="font-semibold text-foreground">
              {complaint.iocBatchName || complaint.iocBatchId || "—"}
            </p>
            <p className="text-xs text-muted">Mã đợt: {complaint.iocBatchId || "—"}</p>
          </div>
          <div className="space-y-1">
            <p className="text-xs font-medium text-muted flex items-center gap-1.5">
              <UserMinus className="h-3.5 w-3.5 text-rose-600" /> Học viên bị khiếu nại
            </p>
            <p className="font-semibold text-foreground">
              {complaint.violatingUserName || "Chưa rõ tên"}
            </p>
            <p className="text-xs text-muted">{complaint.violatingUserEmail || complaint.violatingUserId}</p>
          </div>
          <div className="space-y-1">
            <p className="text-xs font-medium text-muted flex items-center gap-1.5">
              <UserCheck className="h-3.5 w-3.5 text-emerald-600" /> Mentor phụ trách trực tiếp
            </p>
            <p className="font-semibold text-foreground">{complaint.mentorName || "Chưa rõ tên"}</p>
            <p className="text-xs text-muted">{complaint.mentorEmail || complaint.mentorId}</p>
          </div>
        </div>

        {/* Complaint Content & Violation Classification */}
        <div className="rounded-xl border border-border p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h4 className="font-semibold text-foreground flex items-center gap-2">
              <FileWarning className="h-4 w-4 text-amber-600" />
              Nội dung khiếu nại & Mức độ vi phạm
            </h4>
            <div className="flex flex-wrap items-center gap-2">
              <span className={cn("text-xs font-semibold px-2.5 py-1 rounded-full border", effectiveViolation.badgeClass)}>
                {effectiveViolation.label}
              </span>
              {complaint.confirmedViolationType &&
                complaint.confirmedViolationType !== complaint.violationType && (
                  <span className="text-xs text-muted">
                    (HR phân loại ban đầu: {originalViolation.label})
                  </span>
                )}
            </div>
          </div>

          <div className="rounded-lg bg-slate-50 border border-border-subtle px-3 py-2 text-xs text-slate-700 flex items-start gap-2">
            <AlertTriangle className="h-4 w-4 text-amber-600 shrink-0 mt-0.5" />
            <span>
              <span className="font-semibold">Chế tài theo mức độ vi phạm (khi thực thi gỡ học viên):</span>{" "}
              {effectiveViolation.consequence}
            </span>
          </div>

          <div className="space-y-2">
            <div>
              <p className="text-xs font-medium text-muted">Tiêu đề khiếu nại</p>
              <p className="font-medium text-foreground mt-0.5">{complaint.title}</p>
            </div>
            <div>
              <p className="text-xs font-medium text-muted">Mô tả chi tiết</p>
              <p className="text-sm text-foreground whitespace-pre-line mt-0.5">{complaint.description}</p>
            </div>
            {complaint.evidenceNote && (
              <div>
                <p className="text-xs font-medium text-muted">Minh chứng / Ghi chú đính kèm</p>
                <p className="text-sm text-slate-700 bg-slate-50 rounded-lg px-3 py-2 border border-border-subtle whitespace-pre-line mt-1">
                  {complaint.evidenceNote}
                </p>
              </div>
            )}
          </div>
        </div>

        {/* Mentor Proposed Resolution */}
        {proposedMeta && (
          <div className="rounded-xl border border-indigo-200 bg-indigo-50/40 p-4 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h4 className="font-semibold text-indigo-950 flex items-center gap-2">
                <UserPlus className="h-4 w-4 text-indigo-600" />
                Phương án xử lý hiện tại của Mentor
              </h4>
              <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-indigo-100 text-indigo-800 border border-indigo-200">
                {proposedMeta.label}
              </span>
            </div>
            <p className="text-xs text-indigo-900/80">{proposedMeta.description}</p>
            {complaint.proposedAction === "REMOVE_AND_REPLACE" && (
              <div className="rounded-lg bg-white border border-indigo-200/80 px-3 py-2 text-sm">
                <span className="text-xs font-medium text-muted block">Học viên thay thế được Mentor chọn</span>
                <span className="font-semibold text-foreground">
                  {complaint.replacementUserName || complaint.replacementUserEmail || complaint.replacementUserId}
                </span>
                {complaint.replacementUserEmail && complaint.replacementUserName && (
                  <span className="text-xs text-muted ml-2">({complaint.replacementUserEmail})</span>
                )}
              </div>
            )}
            {complaint.mentorResolutionNote && (
              <div>
                <p className="text-xs font-medium text-muted">Giải trình / Phương án chi tiết từ Mentor</p>
                <p className="text-sm text-foreground whitespace-pre-line mt-0.5">
                  {complaint.mentorResolutionNote}
                </p>
              </div>
            )}
          </div>
        )}

        {/* Chronological History Timeline */}
        <div className="space-y-3">
          <h4 className="font-semibold text-foreground flex items-center gap-2">
            <Clock className="h-4 w-4 text-slate-600" />
            Lịch sử luồng xử lý ({complaint.histories?.length ?? 0} sự kiện)
          </h4>
          {!complaint.histories || complaint.histories.length === 0 ? (
            <p className="text-xs text-muted italic">Chưa có lịch sử cập nhật.</p>
          ) : (
            <ol className="relative border-l-2 border-slate-200 ml-2.5 space-y-4">
              {complaint.histories.map((item) => {
                const roleClass = ROLE_BADGE_CLASS[item.actorRole] ?? ROLE_BADGE_CLASS.SYSTEM;
                const actionMeta = item.proposedAction ? PROPOSED_ACTION_META[item.proposedAction] : null;
                return (
                  <li key={item.id} className="ml-5">
                    <span className="absolute -left-[9px] flex h-4 w-4 items-center justify-center rounded-full bg-white ring-2 ring-slate-300">
                      <span className="h-2 w-2 rounded-full bg-primary" />
                    </span>
                    <div className="rounded-xl border border-border-subtle bg-white p-3.5 shadow-2xs space-y-1.5">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-semibold text-sm text-foreground">
                            {EVENT_TYPE_LABEL[item.eventType] || item.eventType}
                          </span>
                          <span className={cn("text-[11px] font-medium px-2 py-0.5 rounded-full border", roleClass)}>
                            {item.actorRole}
                          </span>
                          {item.roundNo > 0 && (
                            <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-slate-100 text-slate-600">
                              Vòng #{item.roundNo}
                            </span>
                          )}
                        </div>
                        <span className="text-xs text-muted">{formatDateTime(item.createdAt)}</span>
                      </div>

                      <div className="text-xs text-muted flex flex-wrap items-center gap-1.5">
                        <span>Thực hiện: <strong className="text-foreground">{item.actorName || item.actorRole}</strong></span>
                        {item.fromStatus && (
                          <>
                            <span>•</span>
                            <span className="font-mono text-[11px]">{item.fromStatus}</span>
                            <ArrowRight className="h-3 w-3" />
                            <span className="font-mono text-[11px] font-semibold text-foreground">{item.toStatus}</span>
                          </>
                        )}
                      </div>

                      {actionMeta && (
                        <div className="text-xs text-indigo-800 bg-indigo-50/70 border border-indigo-100 rounded-lg px-2.5 py-1.5">
                          <span className="font-semibold">Phương án:</span> {actionMeta.label}
                          {item.replacementUserName && (
                            <span> — Thay thế bằng <strong>{item.replacementUserName}</strong></span>
                          )}
                        </div>
                      )}

                      {item.reason && (
                        <p className="text-sm text-slate-800 whitespace-pre-line">
                          <span className="text-xs font-semibold text-muted mr-1">
                            {item.eventType === "STAFF_REJECTED_RESOLUTION" ? "Lý do từ chối:" : "Nội dung / Ghi chú:"}
                          </span>
                          {item.reason}
                        </p>
                      )}

                      {item.suggestion && (
                        <p className="text-sm text-orange-900 bg-orange-50/80 border border-orange-200/70 rounded-lg px-2.5 py-1.5 whitespace-pre-line">
                          <span className="text-xs font-semibold block mb-0.5">Đề xuất từ Staff cho Mentor:</span>
                          {item.suggestion}
                        </p>
                      )}
                    </div>
                  </li>
                );
              })}
            </ol>
          )}
        </div>
      </div>
    </Modal>
  );
}
