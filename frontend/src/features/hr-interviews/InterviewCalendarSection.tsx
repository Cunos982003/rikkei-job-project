import { useState } from "react";
import {
  ChevronLeft,
  ChevronRight,
  ClipboardCheck,
  Clock,
  Info,
  Plus,
  RefreshCw,
  Video,
} from "lucide-react";
import type {
  CompanyInterviewItem,
  InterviewScheduleStatus,
} from "@/api/endpoints/interviews.api";
import type { JobListItem } from "@/api/endpoints/hrJobs.api";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import { MeetRoomLink } from "@/features/interview-room/MeetRoomLink";
import { RoundEvaluationModal } from "./RoundEvaluationModal";
import {
  WEEKDAY_LABELS,
  formatDayShort,
  formatTime,
  toDayKey,
} from "./interviewCalendarUtils";
import { WeekSelectorDropdown } from "./WeekSelectorDropdown";

interface InterviewCalendarSectionProps {
  weekStart: Date;
  weekEnd: Date;
  weekDays: Date[];
  todayKey: string;
  schedules: CompanyInterviewItem[];
  schedulesByDay: Record<string, CompanyInterviewItem[]>;
  companyName?: string;
  jobsById: Map<string, JobListItem>;
  isLoading: boolean;
  isError: boolean;
  isFetching: boolean;
  onPrevWeek: () => void;
  onNextWeek: () => void;
  onSelectWeek: (monday: Date) => void;
  onRefresh: () => void;
  onAddInterview: (targetDate?: Date) => void;
  onSelectDetail: (item: CompanyInterviewItem) => void;
}

const SCHEDULE_STATUS_META: Record<
  InterviewScheduleStatus,
  {
    badgeLabel: string;
    badgeClass: string;
    actionLabel: string;
    actionClass: string;
  }
> = {
  SCHEDULED: {
    badgeLabel: "Đã lên lịch",
    badgeClass: "bg-amber-500/10 border-amber-500/40 text-amber-300",
    actionLabel: "Rikkei Meet",
    actionClass: "bg-[#2563eb] hover:bg-[#1d4ed8] text-white",
  },
  DONE: {
    badgeLabel: "Hoàn thành",
    badgeClass: "bg-emerald-500/10 border-emerald-500/40 text-emerald-400",
    actionLabel: "Đã xong",
    actionClass: "bg-emerald-500/10 border-emerald-500/40 text-emerald-400",
  },
  CANCELLED: {
    badgeLabel: "Đã hủy",
    badgeClass: "bg-rose-500/10 border-rose-500/40 text-rose-400",
    actionLabel: "Đã hủy",
    actionClass: "bg-white/[0.04] border-white/10 text-slate-500",
  },
};

interface InterviewScheduleCardProps {
  item: CompanyInterviewItem;
  displayCompany: string;
  job?: JobListItem;
  sameSlotCount: number;
  onSelectDetail: (item: CompanyInterviewItem) => void;
  onEvaluate: (item: CompanyInterviewItem) => void;
}

function InterviewScheduleCard({
  item,
  displayCompany,
  job,
  sameSlotCount,
  onSelectDetail,
  onEvaluate,
}: InterviewScheduleCardProps) {
  const statusMeta = SCHEDULE_STATUS_META[item.status] ?? SCHEDULE_STATUS_META.SCHEDULED;
  const roundTitle = `Vòng ${item.roundNo} - ${item.roundName}`;
  const mainTitle =
    job?.title || `Đơn ứng tuyển #${item.recruitmentId.substring(0, 8)}`;
  const participantLine = item.candidateEmail
    ? `Ứng viên: ${item.candidateEmail}`
    : item.interviewerEmail
    ? `Người phỏng vấn: ${item.interviewerEmail}`
    : "Nhấn Chi tiết để xem hồ sơ ứng viên";
  const participantTooltip =
    item.candidateEmail && item.interviewerEmail
      ? `Ứng viên: ${item.candidateEmail} • PV: ${item.interviewerEmail}`
      : participantLine;

  return (
    <article
      className={`w-[260px] sm:w-[268px] shrink-0 rounded-xl bg-[#1b1e25] border border-white/10 hover:border-white/25 p-3.5 flex flex-col justify-between transition-colors ${
        item.status === "CANCELLED" ? "opacity-60" : ""
      }`}
    >
      <div>
        {/* Time pill + Status pill */}
        <div className="flex items-center justify-between gap-2">
          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-[#111318] border border-white/10 text-[11px] font-semibold text-slate-100 tabular-nums whitespace-nowrap">
            <Clock className="h-3 w-3 text-[#eb684b] shrink-0" />
            {formatTime(item.startAt)} - {formatTime(item.endAt)}
          </span>

          <span
            className={`inline-flex items-center px-2 py-0.5 rounded-md border text-[10px] font-semibold whitespace-nowrap ${statusMeta.badgeClass}`}
          >
            {statusMeta.badgeLabel}
          </span>
        </div>

        {/* Round pill */}
        <div className="mt-2">
          <span
            title={roundTitle}
            className="inline-flex items-center max-w-full px-2 py-0.5 rounded-md bg-[#eb684b]/15 border border-[#eb684b]/35 text-[10px] font-semibold text-[#f38d76] truncate"
          >
            {roundTitle}
          </span>
        </div>

        {/* Company + Job title + Candidate */}
        <div className="mt-2.5 space-y-0.5">
          <div
            title={displayCompany}
            className="text-[10px] font-semibold uppercase tracking-wide text-slate-400 truncate"
          >
            {displayCompany}
          </div>
          <h3
            title={mainTitle}
            className="text-[13px] font-bold text-slate-100 leading-snug truncate"
          >
            {mainTitle}
          </h3>
          <p
            title={participantTooltip}
            className="text-[11px] text-slate-400 truncate pt-0.5"
          >
            {participantLine}
          </p>
          {sameSlotCount > 1 && (
            <div className="pt-1">
              <span className="inline-flex items-center rounded-md bg-amber-500/15 border border-amber-500/30 px-2 py-0.5 text-[10px] font-semibold text-amber-300">
                {sameSlotCount} ứng viên cùng giờ
              </span>
            </div>
          )}
        </div>
      </div>

      {/* Bottom Action Buttons */}
      <div className="grid grid-cols-2 gap-2 pt-3 mt-3 border-t border-white/[0.08]">
        <button
          type="button"
          onClick={() => onSelectDetail(item)}
          className="min-w-0 inline-flex items-center justify-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-[#242832] hover:bg-[#2d323e] border border-white/10 text-[11px] font-medium text-slate-200 transition-colors cursor-pointer whitespace-nowrap"
        >
          <Info className="h-3 w-3 shrink-0 text-slate-400" />
          <span>Chi tiết</span>
        </button>

        {item.status === "SCHEDULED" && item.meetUrl ? (
          <MeetRoomLink
            meetUrl={item.meetUrl}
            scheduleId={item.scheduleId}
            title="Mở phòng họp Rikkei Meet"
            className={`min-w-0 inline-flex items-center justify-center gap-1.5 px-2.5 py-1.5 rounded-lg text-[11px] font-semibold transition-colors whitespace-nowrap ${statusMeta.actionClass}`}
          >
            <Video className="h-3 w-3 shrink-0" />
            <span>{statusMeta.actionLabel}</span>
          </MeetRoomLink>
        ) : item.status === "DONE" ? (
          <button
            type="button"
            onClick={() => onEvaluate(item)}
            title="Chấm điểm kết quả phỏng vấn"
            className="min-w-0 inline-flex items-center justify-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-emerald-500/20 hover:bg-emerald-500/30 border border-emerald-500/35 text-[11px] font-semibold text-emerald-300 transition-colors cursor-pointer whitespace-nowrap"
          >
            <ClipboardCheck className="h-3 w-3 shrink-0" />
            <span>Chấm điểm</span>
          </button>
        ) : (
          <span
            className={`min-w-0 inline-flex items-center justify-center px-2.5 py-1.5 rounded-lg border text-[11px] font-semibold whitespace-nowrap ${
              item.status === "SCHEDULED"
                ? "bg-white/[0.04] border-white/10 text-slate-400"
                : statusMeta.actionClass
            }`}
          >
            {item.status === "SCHEDULED" ? "Chờ link Meet" : statusMeta.actionLabel}
          </span>
        )}
      </div>
    </article>
  );
}

export function InterviewCalendarSection({
  weekStart,
  weekEnd,
  weekDays,
  todayKey,
  schedules,
  schedulesByDay,
  companyName,
  jobsById,
  isLoading,
  isError,
  isFetching,
  onPrevWeek,
  onNextWeek,
  onSelectWeek,
  onRefresh,
  onAddInterview,
  onSelectDetail,
}: InterviewCalendarSectionProps) {
  const [evaluatingItem, setEvaluatingItem] = useState<CompanyInterviewItem | null>(null);
  const scheduledCount = schedules.filter((s) => s.status === "SCHEDULED").length;
  const displayCompany = companyName?.trim() || "DOANH NGHIỆP";

  return (
    <section
      aria-label="Lịch phỏng vấn doanh nghiệp theo tuần"
      className="rounded-2xl bg-[#0f1115] border border-white/10 p-3.5 sm:p-5 space-y-3.5 text-slate-100 shadow-lg"
    >
      {/* Top Bar matching reference layout */}
      <div className="rounded-2xl bg-[#16181d] border border-white/10 px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2 min-w-0">
          <button
            type="button"
            onClick={onPrevWeek}
            aria-label="Tuần trước"
            title="Tuần trước"
            className="p-2 rounded-xl bg-[#0f1115] border border-white/10 text-slate-300 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
          >
            <ChevronLeft className="h-3.5 w-3.5" />
          </button>

          <WeekSelectorDropdown
            weekStart={weekStart}
            weekEnd={weekEnd}
            onSelectWeek={onSelectWeek}
          />

          <button
            type="button"
            onClick={onNextWeek}
            aria-label="Tuần sau"
            title="Tuần sau"
            className="p-2 rounded-xl bg-[#0f1115] border border-white/10 text-slate-300 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
          >
            <ChevronRight className="h-3.5 w-3.5" />
          </button>

          <button
            type="button"
            onClick={onRefresh}
            aria-label="Làm mới lịch"
            title="Làm mới lịch"
            className="p-2 rounded-xl text-slate-400 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`} />
          </button>
        </div>

        <div className="flex flex-wrap items-center gap-2 sm:gap-2.5">
          <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-semibold bg-[#eb684b]/10 border border-[#eb684b]/45 text-[#f38d76] whitespace-nowrap">
            Tổng số buổi: {schedules.length}
          </span>
          <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-semibold bg-emerald-500/10 border border-emerald-500/45 text-emerald-400 whitespace-nowrap">
            Đã lên lịch: {scheduledCount}
          </span>
          <button
            type="button"
            onClick={() => onAddInterview()}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-[#eb684b] hover:bg-[#dc5638] active:bg-[#c84a2f] text-white shadow-sm transition-colors cursor-pointer whitespace-nowrap"
          >
            <Plus className="h-3.5 w-3.5 stroke-[2.5]" />
            Thêm lịch phỏng vấn
          </button>
        </div>
      </div>

      {/* Weekly 7-Day Horizontal Rows */}
      {isLoading ? (
        <div className="space-y-2.5">
          {Array.from({ length: 7 }).map((_, i) => (
            <Skeleton key={i} className="h-24 rounded-2xl bg-[#16181d]" />
          ))}
        </div>
      ) : isError ? (
        <div className="rounded-2xl bg-[#16181d] border border-white/10 py-12 px-4 text-center space-y-3">
          <p className="text-sm font-medium text-rose-400">
            Không thể tải lịch phỏng vấn doanh nghiệp. Vui lòng kiểm tra kết nối dịch vụ tuyển dụng.
          </p>
          <Button
            size="sm"
            variant="outline"
            onClick={onRefresh}
            className="border-white/15 bg-[#1b1e25] text-slate-200 hover:bg-white/10 hover:text-white"
          >
            Thử lại
          </Button>
        </div>
      ) : (
        <div className="space-y-2.5">
          {weekDays.map((day, idx) => {
            const key = toDayKey(day);
            const dayItems = [...(schedulesByDay[key] ?? [])].sort(
              (a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime()
            );
            const isToday = key === todayKey;
            const hasItems = dayItems.length > 0;

            return (
              <div
                key={key}
                className={`group rounded-2xl border overflow-hidden flex flex-col md:flex-row transition-colors ${
                  isToday
                    ? "bg-[#eb684b]/[0.04] border-[#eb684b]/65 ring-1 ring-[#eb684b]/20"
                    : "bg-[#16181d] border-white/10 hover:border-white/20"
                }`}
              >
                {/* Left Day Column */}
                <div
                  className={`w-full md:w-[184px] shrink-0 px-4 py-3 flex md:flex-col justify-between gap-2 border-b md:border-b-0 ${
                    isToday ? "border-[#eb684b]/20" : "border-white/[0.06]"
                  }`}
                >
                  <div>
                    <div className="flex items-center gap-1.5">
                      <span
                        className={`text-xs sm:text-[13px] font-bold leading-tight ${
                          isToday ? "text-[#eb684b]" : "text-slate-100"
                        }`}
                      >
                        {WEEKDAY_LABELS[idx]}
                      </span>
                      {isToday && (
                        <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-[#eb684b] text-[9px] font-bold uppercase tracking-wide text-white whitespace-nowrap">
                          HÔM NAY
                        </span>
                      )}
                    </div>
                    <div
                      className={`text-[11px] font-medium mt-0.5 tabular-nums ${
                        isToday ? "text-[#f38d76]" : "text-slate-400"
                      }`}
                    >
                      {formatDayShort(day)}
                    </div>
                  </div>

                  <div className="flex items-center gap-1.5">
                    {hasItems && (
                      <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-white/[0.06] border border-white/10 text-[11px] font-medium text-slate-300 tabular-nums whitespace-nowrap">
                        {dayItems.length} buổi
                      </span>
                    )}

                    <button
                      type="button"
                      onClick={() => onAddInterview(day)}
                      aria-label={`Thêm lịch phỏng vấn ${WEEKDAY_LABELS[idx]} ${formatDayShort(day)}`}
                      title={`Thêm lịch ${WEEKDAY_LABELS[idx]} ${formatDayShort(day)}`}
                      className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md border border-transparent text-[11px] font-semibold text-slate-400 hover:text-white group-hover:border-[#eb684b]/45 group-hover:bg-[#eb684b]/15 group-hover:text-[#f38d76] group-focus-within:border-[#eb684b]/45 group-focus-within:bg-[#eb684b]/15 group-focus-within:text-[#f38d76] transition-colors duration-150 cursor-pointer whitespace-nowrap"
                    >
                      <Plus className="h-3.5 w-3.5 stroke-[2.2] shrink-0" />
                      <span className="inline sm:hidden sm:group-hover:inline sm:group-focus-within:inline">
                        Thêm lịch
                      </span>
                    </button>
                  </div>
                </div>

                {/* Right Cards Strip */}
                <div className="flex-1 min-w-0 px-4 py-3 flex items-center">
                  {!hasItems ? (
                    <span className="text-xs text-slate-500 italic py-2">
                      Trống lịch
                    </span>
                  ) : (
                    <div className="w-full flex items-stretch gap-3 overflow-x-auto pb-1.5 hr-dark-scrollbar">
                      {dayItems.map((item) => {
                        const startMs = new Date(item.startAt).getTime();
                        const endMs = new Date(item.endAt).getTime();
                        const sameSlotCount =
                          item.status === "CANCELLED"
                            ? 1
                            : dayItems.filter(
                                (other) =>
                                  other.status !== "CANCELLED" &&
                                  new Date(other.startAt).getTime() < endMs &&
                                  new Date(other.endAt).getTime() > startMs
                              ).length;
                        return (
                          <InterviewScheduleCard
                            key={item.scheduleId}
                            item={item}
                            displayCompany={displayCompany}
                            job={jobsById.get(item.jobId)}
                            sameSlotCount={sameSlotCount}
                            onSelectDetail={onSelectDetail}
                            onEvaluate={setEvaluatingItem}
                          />
                        );
                      })}
                    </div>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}

      {evaluatingItem && (
        <RoundEvaluationModal
          isOpen
          onClose={() => setEvaluatingItem(null)}
          recruitmentId={evaluatingItem.recruitmentId}
          roundId={evaluatingItem.roundId}
          roundNo={evaluatingItem.roundNo}
          roundName={evaluatingItem.roundName}
          candidateEmail={evaluatingItem.candidateEmail}
        />
      )}
    </section>
  );
}
