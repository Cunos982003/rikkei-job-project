import { useState } from "react";
import {
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ClipboardCheck,
  Clock,
  Edit3,
  Info,
  Lock,
  Plus,
  RefreshCw,
  Users,
  Video,
} from "lucide-react";
import type {
  CompanyInterviewItem,
  InterviewScheduleStatus,
} from "@/api/endpoints/interviews.api";
import type { JobListItem } from "@/api/endpoints/hrJobs.api";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { Skeleton } from "@/components/feedback/Skeleton";
import { MeetRoomLink } from "@/features/interview-room/MeetRoomLink";
import { RoundEvaluationModal } from "./RoundEvaluationModal";
import { getRoundScoreMeta } from "./roundScoreUtils";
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
    badgeClass: "bg-amber-500/10 border-amber-500/40 text-amber-600",
    actionLabel: "Rikkei Meet",
    actionClass: "bg-blue-600 hover:bg-blue-700 text-white",
  },
  DONE: {
    badgeLabel: "Hoàn thành",
    badgeClass: "bg-emerald-500/10 border-emerald-500/40 text-emerald-600",
    actionLabel: "Đã xong",
    actionClass: "bg-emerald-500/10 border-emerald-500/40 text-emerald-600",
  },
  CANCELLED: {
    badgeLabel: "Đã hủy",
    badgeClass: "bg-rose-500/10 border-rose-500/40 text-rose-600",
    actionLabel: "Đã hủy",
    actionClass: "bg-background border-border text-muted",
  },
};

function isItemScored(item: CompanyInterviewItem): boolean {
  return getRoundScoreMeta({
    result: item.roundResult,
    score: item.roundScore,
    scoreEditCount: item.roundScoreEditCount,
    maxScoreEdits: item.maxRoundScoreEdits,
    scoreLocked: item.roundScoreLocked,
    recruitmentStatus: item.recruitmentStatus,
  }).isScored;
}

function getSlotStatusMeta(peers: CompanyInterviewItem[]) {
  const hasScheduled = peers.some((p) => p.status === "SCHEDULED");
  if (hasScheduled) {
    return SCHEDULE_STATUS_META.SCHEDULED;
  }
  const allCancelled = peers.every((p) => p.status === "CANCELLED");
  if (allCancelled) {
    return SCHEDULE_STATUS_META.CANCELLED;
  }
  const hasPendingScore = peers.some(
    (p) => p.status === "DONE" && !isItemScored(p)
  );
  if (hasPendingScore) {
    return {
      badgeLabel: "Chờ chấm điểm",
      badgeClass: "bg-amber-500/15 border-amber-500/40 text-amber-500",
      actionLabel: "Chấm điểm",
      actionClass: "bg-amber-500/15 hover:bg-amber-500/25 border-amber-500/35 text-amber-400",
    };
  }
  return SCHEDULE_STATUS_META.DONE;
}

interface SlotGroup {
  key: string;
  peers: CompanyInterviewItem[];
}

function groupDayItemsBySlot(dayItems: CompanyInterviewItem[]): SlotGroup[] {
  const groups: SlotGroup[] = [];
  const bySlotKey = new Map<string, CompanyInterviewItem[]>();

  for (const item of dayItems) {
    if (item.status === "CANCELLED") {
      groups.push({ key: `cancelled-${item.scheduleId}`, peers: [item] });
      continue;
    }
    const slotKey = `${formatTime(item.startAt)}-${formatTime(item.endAt)}`;
    const existing = bySlotKey.get(slotKey);
    if (existing) {
      existing.push(item);
    } else {
      const list = [item];
      bySlotKey.set(slotKey, list);
      groups.push({ key: slotKey, peers: list });
    }
  }
  return groups;
}

interface InterviewScheduleCardProps {
  peers: CompanyInterviewItem[];
  displayCompany: string;
  job?: JobListItem;
  onSelectDetail: (item: CompanyInterviewItem) => void;
  onEvaluate: (item: CompanyInterviewItem) => void;
  onOpenSlotPeers: (peers: CompanyInterviewItem[]) => void;
}

function InterviewScheduleCard({
  peers,
  displayCompany,
  job,
  onSelectDetail,
  onOpenSlotPeers,
}: InterviewScheduleCardProps) {
  const item = peers[0];
  const sameSlotCount = peers.length;
  const scoredCount = peers.filter(isItemScored).length;
  const statusMeta = getSlotStatusMeta(peers);
  const roundTitle = `Vòng ${item.roundNo} - ${item.roundName}`;
  const mainTitle =
    job?.title || `Đơn ứng tuyển #${item.recruitmentId.substring(0, 8)}`;
  const primaryCandidate =
    item.candidateEmail || `Ứng viên #${item.candidateId.substring(0, 8)}`;
  const participantLine =
    sameSlotCount > 1
      ? `Ứng viên: ${primaryCandidate} (+${sameSlotCount - 1} người khác)`
      : item.candidateEmail
      ? `Ứng viên: ${item.candidateEmail}`
      : item.interviewerEmail
      ? `Người phỏng vấn: ${item.interviewerEmail}`
      : "Nhấn Chi tiết để xem hồ sơ ứng viên";
  const participantTooltip =
    sameSlotCount > 1
      ? peers
          .map((p) => p.candidateEmail || `Ứng viên #${p.candidateId.substring(0, 8)}`)
          .join(", ")
      : item.candidateEmail && item.interviewerEmail
      ? `Ứng viên: ${item.candidateEmail} • PV: ${item.interviewerEmail}`
      : participantLine;

  const scheduledPeer = peers.find((p) => p.status === "SCHEDULED" && p.meetUrl);

  return (
    <article
      className={`w-[260px] sm:w-[276px] shrink-0 rounded-xl bg-surface border border-border hover:border-primary/40 p-3.5 flex flex-col justify-between shadow-xs transition-colors ${
        peers.every((p) => p.status === "CANCELLED") ? "opacity-60" : ""
      }`}
    >
      <div>
        {/* Time pill + Status pill */}
        <div className="flex items-center justify-between gap-2">
          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-background border border-border text-[11px] font-semibold text-foreground tabular-nums whitespace-nowrap">
            <Clock className="h-3 w-3 text-primary shrink-0" />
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
            className="inline-flex items-center max-w-full px-2 py-0.5 rounded-md bg-primary/10 border border-primary/25 text-[10px] font-semibold text-primary truncate"
          >
            {roundTitle}
          </span>
        </div>

        {/* Company + Job title + Candidate */}
        <div className="mt-2.5 space-y-0.5">
          <div
            title={displayCompany}
            className="text-[10px] font-semibold uppercase tracking-wide text-muted truncate"
          >
            {displayCompany}
          </div>
          <h3
            title={mainTitle}
            className="text-[13px] font-bold text-foreground leading-snug truncate"
          >
            {mainTitle}
          </h3>
          <p
            title={participantTooltip}
            className="text-[11px] text-muted truncate pt-0.5"
          >
            {participantLine}
          </p>
          {sameSlotCount > 1 && (
            <div className="pt-1.5">
              <button
                type="button"
                onClick={() => onOpenSlotPeers(peers)}
                title="Nhấn để xem danh sách ứng viên và trạng thái chấm điểm"
                className={`w-full inline-flex items-center justify-between gap-1.5 rounded-lg border px-2.5 py-1 text-[10px] font-semibold transition-colors cursor-pointer ${
                  scoredCount === sameSlotCount
                    ? "bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/35 text-emerald-500"
                    : "bg-amber-500/10 hover:bg-amber-500/20 border-amber-500/35 text-amber-500"
                }`}
              >
                <span className="inline-flex items-center gap-1">
                  <Users className="h-3 w-3 shrink-0" />
                  {sameSlotCount} ứng viên cùng giờ
                </span>
                <span className="inline-flex items-center gap-1 text-[10px] opacity-90">
                  {scoredCount === sameSlotCount
                    ? `${scoredCount}/${sameSlotCount} đã chấm`
                    : `Còn ${sameSlotCount - scoredCount} chưa chấm`}
                  <ChevronDown className="h-3 w-3 shrink-0" />
                </span>
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Bottom Action Buttons */}
      <div className="grid grid-cols-2 gap-2 pt-3 mt-3 border-t border-border-subtle">
        <button
          type="button"
          onClick={() =>
            sameSlotCount > 1 ? onOpenSlotPeers(peers) : onSelectDetail(item)
          }
          className={`min-w-0 inline-flex items-center justify-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-background hover:bg-border-subtle border border-border text-[11px] font-medium text-foreground transition-colors cursor-pointer whitespace-nowrap ${
            scheduledPeer && sameSlotCount === 1 ? "" : "col-span-2"
          }`}
        >
          <Info className="h-3 w-3 shrink-0 text-muted" />
          <span>{sameSlotCount > 1 ? "DS ứng viên" : "Chi tiết"}</span>
        </button>

        {scheduledPeer && sameSlotCount === 1 && (
          <MeetRoomLink
            meetUrl={scheduledPeer.meetUrl}
            scheduleId={scheduledPeer.scheduleId}
            title="Mở phòng họp Rikkei Meet"
            className="min-w-0 inline-flex items-center justify-center gap-1.5 px-2.5 py-1.5 rounded-lg text-[11px] font-semibold transition-colors whitespace-nowrap bg-blue-600 hover:bg-blue-700 text-white"
          >
            <Video className="h-3 w-3 shrink-0" />
            <span>Rikkei Meet</span>
          </MeetRoomLink>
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
  const [slotPeersModal, setSlotPeersModal] = useState<CompanyInterviewItem[] | null>(null);
  const scheduledCount = schedules.filter((s) => s.status === "SCHEDULED").length;
  const displayCompany = companyName?.trim() || "DOANH NGHIỆP";

  return (
    <section
      aria-label="Lịch phỏng vấn doanh nghiệp theo tuần"
      className="rounded-2xl bg-surface border border-border p-3.5 sm:p-5 space-y-3.5 text-foreground shadow-sm"
    >
      {/* Top Bar */}
      <div className="rounded-2xl bg-background border border-border px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2 min-w-0">
          <button
            type="button"
            onClick={onPrevWeek}
            aria-label="Tuần trước"
            title="Tuần trước"
            className="p-2 rounded-xl bg-surface border border-border text-muted hover:text-foreground hover:border-primary/40 transition-colors cursor-pointer"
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
            className="p-2 rounded-xl bg-surface border border-border text-muted hover:text-foreground hover:border-primary/40 transition-colors cursor-pointer"
          >
            <ChevronRight className="h-3.5 w-3.5" />
          </button>

          <button
            type="button"
            onClick={onRefresh}
            aria-label="Làm mới lịch"
            title="Làm mới lịch"
            className="p-2 rounded-xl text-muted hover:text-foreground hover:bg-surface transition-colors cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`} />
          </button>
        </div>

        <div className="flex flex-wrap items-center gap-2 sm:gap-2.5">
          <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-semibold bg-primary/10 border border-primary/30 text-primary whitespace-nowrap">
            Tổng số buổi: {schedules.length}
          </span>
          <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-semibold bg-emerald-500/10 border border-emerald-500/35 text-emerald-600 whitespace-nowrap">
            Đã lên lịch: {scheduledCount}
          </span>
          <button
            type="button"
            onClick={() => onAddInterview()}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary hover:bg-primary-hover text-white shadow-sm transition-colors cursor-pointer whitespace-nowrap"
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
            <Skeleton key={i} className="h-24 rounded-2xl" />
          ))}
        </div>
      ) : isError ? (
        <div className="rounded-2xl bg-background border border-border py-12 px-4 text-center space-y-3">
          <p className="text-sm font-medium text-danger">
            Không thể tải lịch phỏng vấn doanh nghiệp. Vui lòng kiểm tra kết nối dịch vụ tuyển dụng.
          </p>
          <Button
            size="sm"
            variant="outline"
            onClick={onRefresh}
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
                    ? "bg-primary/[0.04] border-primary/50 ring-1 ring-primary/15"
                    : "bg-background border-border hover:border-primary/30"
                }`}
              >
                {/* Left Day Column */}
                <div
                  className={`w-full md:w-[184px] shrink-0 px-4 py-3 flex md:flex-col justify-between gap-2 border-b md:border-b-0 ${
                    isToday ? "border-primary/20" : "border-border-subtle"
                  }`}
                >
                  <div>
                    <div className="flex items-center gap-1.5">
                      <span
                        className={`text-xs sm:text-[13px] font-bold leading-tight ${
                          isToday ? "text-primary" : "text-foreground"
                        }`}
                      >
                        {WEEKDAY_LABELS[idx]}
                      </span>
                      {isToday && (
                        <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-primary text-[9px] font-bold uppercase tracking-wide text-white whitespace-nowrap">
                          HÔM NAY
                        </span>
                      )}
                    </div>
                    <div
                      className={`text-[11px] font-medium mt-0.5 tabular-nums ${
                        isToday ? "text-primary" : "text-muted"
                      }`}
                    >
                      {formatDayShort(day)}
                    </div>
                  </div>

                  <div className="flex items-center gap-1.5">
                    {hasItems && (
                      <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-surface border border-border text-[11px] font-medium text-foreground tabular-nums whitespace-nowrap">
                        {dayItems.length} buổi
                      </span>
                    )}

                    <button
                      type="button"
                      onClick={() => onAddInterview(day)}
                      aria-label={`Thêm lịch phỏng vấn ${WEEKDAY_LABELS[idx]} ${formatDayShort(day)}`}
                      title={`Thêm lịch ${WEEKDAY_LABELS[idx]} ${formatDayShort(day)}`}
                      className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md border border-transparent text-[11px] font-semibold text-muted hover:text-primary group-hover:border-primary/35 group-hover:bg-primary/10 group-hover:text-primary group-focus-within:border-primary/35 group-focus-within:bg-primary/10 group-focus-within:text-primary transition-colors duration-150 cursor-pointer whitespace-nowrap"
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
                      {groupDayItemsBySlot(dayItems).map((group) => (
                        <InterviewScheduleCard
                          key={group.key}
                          peers={group.peers}
                          displayCompany={displayCompany}
                          job={jobsById.get(group.peers[0].jobId)}
                          onSelectDetail={onSelectDetail}
                          onEvaluate={setEvaluatingItem}
                          onOpenSlotPeers={setSlotPeersModal}
                        />
                      ))}
                    </div>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}

      {slotPeersModal && slotPeersModal.length > 0 && (
        <Modal
          isOpen
          onClose={() => setSlotPeersModal(null)}
          title={`Ứng viên khung giờ ${formatTime(slotPeersModal[0].startAt)} - ${formatTime(slotPeersModal[0].endAt)}`}
          description={`Tổng cộng ${slotPeersModal.length} ứng viên • ${slotPeersModal.filter(isItemScored).length} đã chấm điểm • ${slotPeersModal.filter((p) => !isItemScored(p)).length} chưa chấm điểm`}
          size="lg"
          footer={
            <Button variant="outline" size="sm" onClick={() => setSlotPeersModal(null)}>
              Đóng
            </Button>
          }
        >
          <div className="divide-y divide-border rounded-xl border border-border overflow-hidden">
            {slotPeersModal.map((peer) => {
              const peerScoreMeta = getRoundScoreMeta({
                result: peer.roundResult,
                score: peer.roundScore,
                scoreEditCount: peer.roundScoreEditCount,
                maxScoreEdits: peer.maxRoundScoreEdits,
                scoreLocked: peer.roundScoreLocked,
                recruitmentStatus: peer.recruitmentStatus,
              });
              const scored = peerScoreMeta.isScored;
              const peerJobTitle =
                jobsById.get(peer.jobId)?.title ||
                `Đơn #${peer.recruitmentId.substring(0, 8)}`;
              const peerStatusMeta = getSlotStatusMeta([peer]);
              return (
                <div
                  key={peer.scheduleId}
                  className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 bg-surface hover:bg-background/60 transition-colors"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-semibold text-foreground">
                        {peer.candidateEmail || `Ứng viên #${peer.candidateId.substring(0, 8)}`}
                      </span>
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-md border text-[10px] font-semibold ${peerStatusMeta.badgeClass}`}
                      >
                        {peerStatusMeta.badgeLabel}
                      </span>
                      {scored ? (
                        <Badge variant="verified" size="sm">
                          Đã chấm điểm ({peer.roundResult}
                          {peer.roundScore !== null && peer.roundScore !== undefined
                            ? ` • ${peer.roundScore}/100`
                            : ""}
                          )
                        </Badge>
                      ) : (
                        <Badge variant="warning" size="sm">
                          Chưa chấm điểm
                        </Badge>
                      )}
                    </div>
                    <div className="text-xs text-muted">
                      Vòng {peer.roundNo} - {peer.roundName} • {peerJobTitle}
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => {
                        setSlotPeersModal(null);
                        onSelectDetail(peer);
                      }}
                    >
                      Chi tiết
                    </Button>
                    {peer.status === "DONE" && (
                      !scored ? (
                        <Button
                          size="sm"
                          variant="primary"
                          leftIcon={<ClipboardCheck className="h-3.5 w-3.5" />}
                          onClick={() => {
                            setSlotPeersModal(null);
                            setEvaluatingItem(peer);
                          }}
                        >
                          Chấm điểm
                        </Button>
                      ) : peerScoreMeta.isLocked ? (
                        <Button
                          size="sm"
                          variant="outline"
                          disabled
                          leftIcon={<Lock className="h-3.5 w-3.5" />}
                        >
                          Đã khóa sửa điểm
                        </Button>
                      ) : (
                        <Button
                          size="sm"
                          variant="outline"
                          leftIcon={<Edit3 className="h-3.5 w-3.5" />}
                          onClick={() => {
                            setSlotPeersModal(null);
                            setEvaluatingItem(peer);
                          }}
                        >
                          Sửa điểm ({peerScoreMeta.editCount}/{peerScoreMeta.maxEdits})
                        </Button>
                      )
                    )}
                    {peer.status === "SCHEDULED" && peer.meetUrl && (
                      <MeetRoomLink
                        meetUrl={peer.meetUrl}
                        scheduleId={peer.scheduleId}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold transition-colors"
                      >
                        <Video className="h-3.5 w-3.5" />
                        Rikkei Meet
                      </MeetRoomLink>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </Modal>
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
