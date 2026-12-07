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
import type {
  CompanyInterviewInvitationItem,
  InterviewInvitationStatus,
  InterviewSlotItem,
} from "@/api/endpoints/interviews.api";
import { MeetRoomLink } from "@/features/interview-room/MeetRoomLink";
import { buildShareableMeetUrl } from "@/features/interview-room/meetLinkUtils";
import { formatTime, isSlotSelectable } from "./interviewCalendarUtils";
import type { InviteSlotsActionMode } from "./InviteRoundSlotsModal";

const INVITATION_STATUS_META: Record<
  InterviewInvitationStatus,
  { label: string; badgeClass: string }
> = {
  PENDING_CANDIDATE: {
    label: "Chờ ứng viên chọn",
    badgeClass: "bg-amber-50 border-amber-200 text-amber-700 dark:bg-amber-500/15 dark:border-amber-500/40 dark:text-amber-300",
  },
  EXPIRED: {
    label: "Quá hạn phản hồi",
    badgeClass: "bg-rose-50 border-rose-200 text-rose-700 dark:bg-rose-500/15 dark:border-rose-500/40 dark:text-rose-300",
  },
  SCHEDULED: {
    label: "Đã chốt lịch",
    badgeClass: "bg-emerald-50 border-emerald-200 text-emerald-700 dark:bg-emerald-500/15 dark:border-emerald-500/40 dark:text-emerald-300",
  },
  DONE: {
    label: "Hoàn thành",
    badgeClass: "bg-teal-50 border-teal-200 text-teal-700 dark:bg-teal-500/15 dark:border-teal-500/40 dark:text-teal-300",
  },
  CANCELLED: {
    label: "Đã hủy / Đổi lịch",
    badgeClass: "bg-slate-100 border-slate-200 text-slate-600 dark:bg-white/[0.06] dark:border-white/15 dark:text-slate-400",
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
      chipClass: "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-500/40 dark:bg-emerald-500/10 dark:text-emerald-200",
      tagClass: "bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300",
    };
  }
  if (slot.status === "CANCELLED") {
    return {
      label: "Đã hủy",
      chipClass: "border-slate-200 bg-slate-100 text-slate-500 opacity-75 line-through dark:border-white/10 dark:bg-[#14161b] dark:text-slate-500",
      tagClass: "bg-slate-200 text-slate-600 dark:bg-white/[0.06] dark:text-slate-400",
    };
  }
  if (slot.status === "EXPIRED" || !isSlotSelectable(slot, slotsResponseDeadline, nowMs)) {
    return {
      label: "Quá hạn",
      chipClass: "border-rose-200 bg-rose-50 text-rose-700 line-through dark:border-rose-500/35 dark:bg-rose-500/[0.07] dark:text-rose-200",
      tagClass: "bg-rose-100 text-rose-700 dark:bg-rose-500/20 dark:text-rose-300",
    };
  }
  return {
    label: "Đang mở",
    chipClass: "border-amber-200 bg-amber-50 text-foreground dark:border-amber-500/35 dark:bg-amber-500/[0.07] dark:text-slate-100",
    tagClass: "bg-amber-100 text-amber-700 dark:bg-amber-500/20 dark:text-amber-300",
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
  const canModifyRound = item.applicationStatus === "INTERVIEW";
  const canAddSlots =
    canModifyRound && item.invitationStatus === "PENDING_CANDIDATE";
  const canReschedule =
    canModifyRound && item.invitationStatus !== "DONE";

  const copyMeetUrl = async (meetUrl: string) => {
    try {
      await navigator.clipboard.writeText(meetUrl);
      toast.success("Đã sao chép đường dẫn Rikkei Meet");
    } catch {
      toast.error("Không thể sao chép liên kết");
    }
  };

  return (
    <article className="rounded-2xl bg-surface border border-border hover:border-primary/30 p-4 sm:p-5 space-y-4 transition-colors dark:bg-[#16181d] dark:border-white/10 dark:hover:border-white/20">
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

          <span className="inline-flex items-center px-2.5 py-1 rounded-full bg-[#eb684b]/15 border border-[#eb684b]/35 text-[11px] font-semibold text-[#f38d76] whitespace-nowrap">
            Vòng {item.roundNo} - {item.roundName}
          </span>

          {item.interviewExpiredCount > 0 && (
            <span
              className={`inline-flex items-center px-2.5 py-0.5 rounded-full border text-[10px] font-semibold ${
                item.interviewExpiredCount >= 3
                  ? "bg-rose-500/15 border-rose-500/45 text-rose-300"
                  : "bg-amber-500/10 border-amber-500/35 text-amber-300"
              }`}
            >
              Quá hạn: {item.interviewExpiredCount}/3 lần
            </span>
          )}

          {item.applicationStatus !== "INTERVIEW" && (
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-full bg-slate-100 border border-slate-200 text-[10px] font-medium text-slate-600 dark:bg-white/[0.06] dark:border-white/10 dark:text-slate-300">
              Đơn: {APP_STATUS_LABEL[item.applicationStatus] ?? item.applicationStatus}
            </span>
          )}
        </div>

        {item.sentAt && (
          <span className="text-[11px] text-muted tabular-nums dark:text-slate-400">
            Gửi gần nhất: {formatDateTimeShort(item.sentAt)}
          </span>
        )}
      </div>

      {item.applicationStatus === "REJECTED" && item.interviewExpiredCount >= 3 && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2 text-xs text-rose-700 dark:border-rose-500/35 dark:bg-rose-500/10 dark:text-rose-300">
          Đơn ứng tuyển đã tự động bị đánh rớt (<strong>Từ chối</strong>) do quá hạn phản hồi lịch phỏng vấn 3/3 lần.
        </div>
      )}

      {/* Candidate & Job Identity */}
      <div className="space-y-1">
        <div className="text-[10px] font-semibold uppercase tracking-wider text-muted dark:text-slate-400">
          {displayCompany}
        </div>
        <h3 className="text-sm sm:text-base font-bold text-foreground leading-snug dark:text-slate-100">
          {jobTitle}
        </h3>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted pt-0.5 dark:text-slate-400">
          <span className="inline-flex items-center gap-1.5">
            <Mail className="h-3.5 w-3.5 text-[#eb684b] shrink-0" />
            Ứng viên:{" "}
            <strong className="font-medium text-foreground dark:text-slate-200">
              {item.candidateEmail || `#${item.candidateId.substring(0, 8)}`}
            </strong>
          </span>
          {item.interviewerEmail && (
            <span>
              Người phỏng vấn:{" "}
              <strong className="font-medium text-foreground dark:text-slate-300">
                {item.interviewerEmail}
              </strong>
            </span>
          )}
          {item.slotsResponseDeadline ? (
            <span className="text-amber-300/90 tabular-nums">
              Hạn chọn khung: {formatDateTimeShort(item.slotsResponseDeadline)}
            </span>
          ) : item.invitationStatus === "PENDING_CANDIDATE" ? (
            <span className="text-muted dark:text-slate-400">
              Hạn chọn: theo giờ bắt đầu từng khung
            </span>
          ) : null}
        </div>
      </div>

      {/* Proposed Slots Chips */}
      <div className="space-y-2">
        <div className="flex items-center justify-between text-[11px] text-muted dark:text-slate-400">
          <span className="font-medium">
            Khung giờ đã đề xuất ({item.totalSlotsCount} khung)
          </span>
          {item.invitationStatus === "PENDING_CANDIDATE" && (
            <span className="text-amber-300/90 font-medium">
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
        <div className="rounded-xl bg-emerald-50 border border-emerald-200 px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2.5 dark:bg-[#111318] dark:border-emerald-500/30">
          <div className="text-xs text-foreground space-y-0.5 dark:text-slate-200">
            <div className="font-semibold text-emerald-400 flex items-center gap-1.5">
              <Video className="h-3.5 w-3.5 shrink-0" />
              Đã chốt ca:{" "}
              <span className="tabular-nums text-foreground dark:text-slate-100">
                {formatSlotDate(item.schedule.startAt)} •{" "}
                {formatTime(item.schedule.startAt)} -{" "}
                {formatTime(item.schedule.endAt)}
              </span>
            </div>
            <div className="text-[11px] text-muted break-all dark:text-slate-400">
              {buildShareableMeetUrl(item.schedule.meetUrl, item.schedule.id)}
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() => void copyMeetUrl(buildShareableMeetUrl(item.schedule!.meetUrl, item.schedule!.id))}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-surface hover:bg-slate-100 border border-border text-[11px] font-medium text-foreground transition-colors cursor-pointer dark:bg-[#242832] dark:hover:bg-[#2d323e] dark:border-white/10 dark:text-slate-200"
            >
              <Copy className="h-3 w-3" />
              Copy link
            </button>
            {item.schedule.status === "SCHEDULED" && (
              <MeetRoomLink
                meetUrl={item.schedule.meetUrl}
                scheduleId={item.schedule.id}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#2563eb] hover:bg-[#1d4ed8] text-[11px] font-semibold text-white transition-colors"
              >
                <Video className="h-3 w-3" />
                Rikkei Meet
              </MeetRoomLink>
            )}
          </div>
        </div>
      )}

      {/* Footer Actions */}
      <div className="pt-3 border-t border-border flex flex-wrap items-center justify-between gap-2 dark:border-white/[0.08]">
        <button
          type="button"
          onClick={() => onOpenApplication(item.recruitmentId)}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-50 hover:bg-slate-100 border border-border text-xs font-medium text-foreground transition-colors cursor-pointer dark:bg-[#242832] dark:hover:bg-[#2d323e] dark:border-white/10 dark:text-slate-200"
        >
          <span>Xem đơn ứng tuyển</span>
          <ArrowRight className="h-3.5 w-3.5 text-muted dark:text-slate-400" />
        </button>

        <div className="flex flex-wrap items-center gap-2">
          {canAddSlots && (
            <button
              type="button"
              onClick={() => onOpenSlotAction(item, "ADD_SLOTS")}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-50 hover:bg-slate-100 border border-border text-xs font-medium text-foreground transition-colors cursor-pointer dark:bg-white/[0.06] dark:hover:bg-white/[0.12] dark:border-white/15 dark:text-slate-100"
            >
              <CalendarPlus className="h-3.5 w-3.5 text-[#f38d76]" />
              Bổ sung khung giờ
            </button>
          )}

          {canReschedule && (
            <button
              type="button"
              onClick={() => onOpenSlotAction(item, "RESCHEDULE")}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#eb684b]/15 hover:bg-[#eb684b]/25 border border-[#eb684b]/40 text-xs font-semibold text-[#f38d76] hover:text-white transition-colors cursor-pointer"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              {item.invitationStatus === "EXPIRED" ||
              item.invitationStatus === "CANCELLED"
                ? "Gửi khung giờ mới"
                : "Đổi lịch"}
            </button>
          )}
        </div>
      </div>
    </article>
  );
}
