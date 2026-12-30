import {
  ArrowRight,
  CalendarPlus,
  CheckCircle2,
  Clock,
  Copy,
  Mail,
  RefreshCw,
  Video,
  XCircle,
} from "lucide-react";
import { toast } from "sonner";
import type { JobListItem } from "@/api/endpoints/hrJobs.api";
import { Button } from "@/components/common/Button";
import type {
  CompanyInterviewInvitationItem,
  InterviewInvitationStatus,
  InterviewSlotItem,
} from "@/api/endpoints/interviews.api";
import { MeetRoomLink } from "@/features/interview-room/MeetRoomLink";
import { buildShareableMeetUrl } from "@/features/interview-room/meetLinkUtils";
import { formatTime, isSlotSelectable } from "./interviewCalendarUtils";
import type { InviteSlotsActionMode } from "./InviteRoundSlotsModal";
import { shouldToastInCatch } from "@/utils/jobSafety";

const INVITATION_STATUS_META: Record<
  InterviewInvitationStatus,
  { label: string; badgeClass: string }
> = {
  PENDING_CANDIDATE: {
    label: "Chờ ứng viên chọn",
    badgeClass: "bg-amber-500/10 border-amber-500/40 text-amber-600",
  },
  EXPIRED: {
    label: "Quá hạn phản hồi",
    badgeClass: "bg-rose-500/10 border-rose-500/35 text-rose-600",
  },
  SCHEDULED: {
    label: "Đã chốt lịch",
    badgeClass: "bg-emerald-500/10 border-emerald-500/35 text-emerald-600",
  },
  DONE: {
    label: "Hoàn thành",
    badgeClass: "bg-emerald-500/10 border-emerald-500/35 text-emerald-600",
  },
  CANCELLED: {
    label: "Đã hủy / Đổi lịch",
    badgeClass: "bg-slate-500/10 border-border text-muted",
  },
};

const APP_STATUS_LABEL: Record<string, string> = {
  SUBMITTED: "Mới nộp",
  SCREENING: "Sàng lọc",
  INTERVIEW: "Đang phỏng vấn",
  OFFER: "Đã gửi Offer",
  HIRED: "Đã tuyển",
  REJECTED: "Từ chối",
  WITHDRAWN: "Ứng viên đã rút đơn",
};

function formatDateTimeShort(iso: string): string {
  const date = new Date(iso);
  return date.toLocaleString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function formatSlotDate(iso: string): string {
  return new Date(iso).toLocaleDateString("vi-VN", {
    weekday: "short",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

function getSlotTagMeta(
  slot: InterviewSlotItem,
  slotsResponseDeadline: string | null,
  nowMs: number
) {
  if (slot.status === "PICKED") {
    return {
      label: "Đã chọn",
      chipClass: "border-emerald-500/35 bg-emerald-500/10 text-emerald-600",
      tagClass: "bg-emerald-500/15 text-emerald-600",
    };
  }
  if (slot.status === "CANCELLED") {
    return {
      label: "Đã hủy",
      chipClass: "border-border bg-surface text-muted opacity-75 line-through",
      tagClass: "bg-slate-500/10 text-muted",
    };
  }
  if (slot.status === "EXPIRED" || !isSlotSelectable(slot, slotsResponseDeadline, nowMs)) {
    return {
      label: "Quá hạn",
      chipClass: "border-rose-500/35 bg-rose-500/10 text-rose-600 line-through",
      tagClass: "bg-rose-500/15 text-rose-600",
    };
  }
  return {
    label: "Đang mở",
    chipClass: "border-amber-500/35 bg-amber-500/10 text-foreground",
    tagClass: "bg-amber-500/15 text-amber-600",
  };
}

interface SentInvitationCardProps {
  item: CompanyInterviewInvitationItem;
  companyName?: string;
  job?: JobListItem;
  nowMs: number;
  onOpenApplication: (recruitmentId: string) => void;
  onOpenSlotAction: (
    item: CompanyInterviewInvitationItem,
    mode: InviteSlotsActionMode
  ) => void;
}

export function SentInvitationCard({
  item,
  companyName,
  job,
  nowMs,
  onOpenApplication,
  onOpenSlotAction,
}: SentInvitationCardProps) {
  const statusMeta =
    INVITATION_STATUS_META[item.invitationStatus] ??
    INVITATION_STATUS_META.PENDING_CANDIDATE;
  const displayCompany = companyName?.trim() || "DOANH NGHIỆP";
  const jobTitle =
    job?.title || `Đơn ứng tuyển #${item.recruitmentId.substring(0, 8)}`;
  const isJobClosed = (item.jobStatus ?? job?.status) === "CLOSED";
  const canModifyRound = item.applicationStatus === "INTERVIEW" && !isJobClosed;
  const canAddSlots =
    canModifyRound && item.invitationStatus === "PENDING_CANDIDATE";
  const canReschedule =
    canModifyRound && item.invitationStatus !== "DONE";

  const copyMeetUrl = async (meetUrl: string) => {
    try {
      await navigator.clipboard.writeText(meetUrl);
      toast.success("Đã sao chép đường dẫn Rikkei Meet");
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể sao chép liên kết");
      }
    }
  };

  return (
    <article className="rounded-2xl bg-background border border-border hover:border-primary/40 p-4 sm:p-5 space-y-4 transition-colors">
      {/* Top Row: Status + Round + Sent Time */}
      <div className="flex flex-wrap items-center justify-between gap-2.5">
        <div className="flex flex-wrap items-center gap-2">
          <span
            className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full border text-[11px] font-semibold whitespace-nowrap ${statusMeta.badgeClass}`}
          >
            {item.invitationStatus === "SCHEDULED" ||
            item.invitationStatus === "DONE" ? (
              <CheckCircle2 className="h-3 w-3 shrink-0" />
            ) : item.invitationStatus === "CANCELLED" ? (
              <XCircle className="h-3 w-3 shrink-0" />
            ) : (
              <Clock className="h-3 w-3 shrink-0" />
            )}
            {statusMeta.label}
          </span>

          <span className="inline-flex items-center px-2.5 py-1 rounded-full bg-primary/10 border border-primary/30 text-[11px] font-semibold text-primary whitespace-nowrap">
            Vòng {item.roundNo} - {item.roundName}
          </span>

          {item.interviewExpiredCount > 0 && (
            <span
              className={`inline-flex items-center px-2.5 py-0.5 rounded-full border text-[10px] font-semibold ${
                item.interviewExpiredCount >= 3
                  ? "bg-rose-500/10 border-rose-500/40 text-rose-600"
                  : "bg-amber-500/10 border-amber-500/40 text-amber-600"
              }`}
            >
              Quá hạn: {item.interviewExpiredCount}/3 lần
            </span>
          )}

          {item.applicationStatus !== "INTERVIEW" && (
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-full bg-surface border border-border text-[10px] font-medium text-muted">
              Đơn: {APP_STATUS_LABEL[item.applicationStatus] ?? item.applicationStatus}
            </span>
          )}

          {isJobClosed && (
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-full bg-amber-500/10 border border-amber-500/30 text-[10px] font-semibold text-amber-700 dark:text-amber-300">
              Tin đã đóng • Chỉ xem
            </span>
          )}
        </div>

        {item.sentAt && (
          <span className="text-[11px] text-muted tabular-nums">
            Gửi gần nhất: {formatDateTimeShort(item.sentAt)}
          </span>
        )}
      </div>

      {item.applicationStatus === "REJECTED" && item.interviewExpiredCount >= 3 && (
        <div className="rounded-xl border border-rose-500/35 bg-rose-500/10 px-3.5 py-2 text-xs text-rose-600">
          Đơn ứng tuyển đã tự động bị đánh rớt (<strong>Từ chối</strong>) do quá hạn phản hồi lịch phỏng vấn 3/3 lần.
        </div>
      )}

      {/* Candidate & Job Identity */}
      <div className="space-y-1">
        <div className="text-[10px] font-semibold uppercase tracking-wider text-muted">
          {displayCompany}
        </div>
        <h3 className="text-sm sm:text-base font-bold text-foreground leading-snug">
          {jobTitle}
        </h3>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted pt-0.5">
          <span className="inline-flex items-center gap-1.5">
            <Mail className="h-3.5 w-3.5 text-primary shrink-0" />
            Ứng viên:{" "}
            <strong className="font-medium text-foreground">
              {item.candidateEmail || `#${item.candidateId.substring(0, 8)}`}
            </strong>
          </span>
          {item.interviewerEmail && (
            <span>
              Người phỏng vấn:{" "}
              <strong className="font-medium text-foreground">
                {item.interviewerEmail}
              </strong>
            </span>
          )}
          {item.slotsResponseDeadline ? (
            <span className="text-amber-600 tabular-nums">
              Hạn chọn khung: {formatDateTimeShort(item.slotsResponseDeadline)}
            </span>
          ) : item.invitationStatus === "PENDING_CANDIDATE" ? (
            <span className="text-muted">
              Hạn chọn: theo giờ bắt đầu từng khung
            </span>
          ) : null}
        </div>
      </div>

      {/* Proposed Slots Chips */}
      <div className="space-y-2">
        <div className="flex items-center justify-between text-[11px] text-muted">
          <span className="font-medium">
            Khung giờ đã đề xuất ({item.totalSlotsCount} khung)
          </span>
          {item.invitationStatus === "PENDING_CANDIDATE" && (
            <span className="text-amber-600 font-medium">
              Còn {item.openSlotsCount} khung đang chờ ứng viên chốt
            </span>
          )}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2">
          {item.slots.map((slot) => {
            const slotMeta = getSlotTagMeta(
              slot,
              item.slotsResponseDeadline,
              nowMs
            );
            return (
              <div
                key={slot.id}
                className={`rounded-xl border px-3 py-2 flex items-center justify-between gap-2 text-xs ${slotMeta.chipClass}`}
              >
                <div className="min-w-0">
                  <div className="font-semibold tabular-nums truncate">
                    {formatSlotDate(slot.startAt)}
                  </div>
                  <div className="text-[11px] opacity-85 tabular-nums">
                    {formatTime(slot.startAt)} - {formatTime(slot.endAt)}
                  </div>
                </div>
                <span
                  className={`px-2 py-0.5 rounded-md text-[10px] font-semibold whitespace-nowrap shrink-0 no-underline ${slotMeta.tagClass}`}
                >
                  {slotMeta.label}
                </span>
              </div>
            );
          })}
        </div>
      </div>

      {/* Confirmed Meet Banner when scheduled/done */}
      {item.schedule && (
        <div className="rounded-xl bg-emerald-500/10 border border-emerald-500/35 px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2.5">
          <div className="text-xs text-foreground space-y-0.5">
            <div className="font-semibold text-emerald-600 flex items-center gap-1.5">
              <Video className="h-3.5 w-3.5 shrink-0" />
              Đã chốt ca:{" "}
              <span className="tabular-nums text-foreground">
                {formatSlotDate(item.schedule.startAt)} •{" "}
                {formatTime(item.schedule.startAt)} -{" "}
                {formatTime(item.schedule.endAt)}
              </span>
            </div>
            <div className="text-[11px] text-muted break-all">
              {buildShareableMeetUrl(item.schedule.meetUrl, item.schedule.id)}
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <Button
              type="button"
              size="sm"
              variant="outline"
              leftIcon={<Copy className="h-3 w-3" />}
              onClick={() => void copyMeetUrl(buildShareableMeetUrl(item.schedule!.meetUrl, item.schedule!.id))}
              className="px-2.5 py-1.5 text-[11px]"
            >
              Copy link
            </Button>
            {item.schedule.status === "SCHEDULED" && !isJobClosed && (
              <MeetRoomLink
                meetUrl={item.schedule.meetUrl}
                scheduleId={item.schedule.id}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 hover:bg-blue-700 text-[11px] font-semibold text-white transition-colors"
              >
                <Video className="h-3 w-3" />
                Rikkei Meet
              </MeetRoomLink>
            )}
          </div>
        </div>
      )}

      {/* Footer Actions */}
      <div className="pt-3 border-t border-border flex flex-wrap items-center justify-between gap-2">
        <Button
          type="button"
          size="sm"
          variant="outline"
          rightIcon={<ArrowRight className="h-3.5 w-3.5 text-muted" />}
          onClick={() => onOpenApplication(item.recruitmentId)}
        >
          Xem đơn ứng tuyển
        </Button>

        <div className="flex flex-wrap items-center gap-2">
          {canAddSlots && (
            <Button
              type="button"
              size="sm"
              variant="outline"
              leftIcon={<CalendarPlus className="h-3.5 w-3.5 text-primary" />}
              onClick={() => onOpenSlotAction(item, "ADD_SLOTS")}
            >
              Bổ sung khung giờ
            </Button>
          )}

          {canReschedule && (
            <Button
              type="button"
              size="sm"
              variant="secondary"
              leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
              onClick={() => onOpenSlotAction(item, "RESCHEDULE")}
            >
              {item.invitationStatus === "EXPIRED" ||
              item.invitationStatus === "CANCELLED"
                ? "Gửi khung giờ mới"
                : "Đổi lịch"}
            </Button>
          )}
        </div>
      </div>
    </article>
  );
}
