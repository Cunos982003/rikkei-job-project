import React from "react";
import { Clock } from "lucide-react";

export interface InterviewCountdownBarProps {
  remainingSeconds: number;
  startedAt?: string | null;
  deadlineAt?: string | null;
  fallbackTotalSeconds?: number;
  label: React.ReactNode;
  expiredLabel?: string;
  className?: string;
}

function computeTotalSeconds(
  startedAt?: string | null,
  deadlineAt?: string | null,
  fallbackTotalSeconds = 300
): number {
  if (startedAt && deadlineAt) {
    const startMs = new Date(startedAt).getTime();
    const endMs = new Date(deadlineAt).getTime();
    if (!Number.isNaN(startMs) && !Number.isNaN(endMs) && endMs > startMs) {
      return Math.max(1, Math.round((endMs - startMs) / 1000));
    }
  }
  return Math.max(1, fallbackTotalSeconds);
}

function formatCountdownClock(seconds: number): string {
  const safe = Math.max(0, Math.floor(seconds));
  const mins = Math.floor(safe / 60);
  const secs = safe % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export const InterviewCountdownBar: React.FC<InterviewCountdownBarProps> = ({
  remainingSeconds,
  startedAt,
  deadlineAt,
  fallbackTotalSeconds = 300,
  label,
  expiredLabel = "Hết giờ (00:00)",
  className = "",
}) => {
  const safeRemaining = Math.max(0, remainingSeconds);
  const totalSeconds = computeTotalSeconds(startedAt, deadlineAt, fallbackTotalSeconds);
  const progressPercent = Math.min(100, Math.max(0, (safeRemaining / totalSeconds) * 100));
  const isExpired = safeRemaining === 0;
  const isDanger = safeRemaining <= 30;
  const isWarning = !isDanger && safeRemaining <= 60;

  const containerTone = isDanger
    ? "border-rose-300 bg-rose-50/90 text-rose-700"
    : isWarning
    ? "border-amber-300 bg-amber-50/90 text-amber-800"
    : "border-border bg-slate-50/90 text-foreground";

  const trackTone = isDanger
    ? "bg-rose-200/70"
    : isWarning
    ? "bg-amber-200/70"
    : "bg-slate-200/80";

  const fillTone = isDanger
    ? "bg-rose-500"
    : isWarning
    ? "bg-amber-500"
    : "bg-primary";

  return (
    <div
      className={`rounded-xl border px-3 py-2 text-xs font-medium space-y-1.5 ${containerTone} ${className}`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-1.5 min-w-0">
          <Clock
            className={`h-3.5 w-3.5 shrink-0 ${
              isDanger && !isExpired ? "animate-pulse" : ""
            }`}
          />
          <span className="truncate">{label}</span>
        </div>
        <span
          className={`font-mono text-sm font-bold tabular-nums shrink-0 ${
            isDanger && !isExpired ? "animate-pulse" : ""
          }`}
        >
          {isExpired ? expiredLabel : formatCountdownClock(safeRemaining)}
        </span>
      </div>
      <div
        role="progressbar"
        aria-label="Thời gian trả lời còn lại"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(progressPercent)}
        className={`h-1.5 w-full overflow-hidden rounded-full ${trackTone}`}
      >
        <div
          className={`h-full rounded-full transition-[width] duration-1000 ease-linear ${fillTone}`}
          style={{ width: `${progressPercent}%` }}
        />
      </div>
    </div>
  );
};
