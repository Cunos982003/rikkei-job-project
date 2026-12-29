import type { InterviewRoundResult, RecruitmentStatus } from "@/api/endpoints/recruitment.api";

export const MAX_ROUND_SCORE_EDITS = 2;

export interface RoundScoreMeta {
  isScored: boolean;
  editCount: number;
  maxEdits: number;
  remainingEdits: number;
  isLocked: boolean;
  leftInterviewStage: boolean;
  jobClosed: boolean;
}

export function getRoundScoreMeta(input: {
  result?: InterviewRoundResult | null;
  score?: number | null;
  scoreEditCount?: number | null;
  maxScoreEdits?: number | null;
  scoreLocked?: boolean | null;
  recruitmentStatus?: RecruitmentStatus | string | null;
  jobStatus?: string | null;
}): RoundScoreMeta {
  const isScored =
    (input.result !== undefined && input.result !== null && input.result !== "PENDING") ||
    (input.score !== undefined && input.score !== null);
  const editCount = Math.max(0, input.scoreEditCount ?? 0);
  const maxEdits = Math.max(1, input.maxScoreEdits ?? MAX_ROUND_SCORE_EDITS);
  const leftInterviewStage = Boolean(
    input.recruitmentStatus && input.recruitmentStatus !== "INTERVIEW"
  );
  const jobClosed = input.jobStatus === "CLOSED" || input.jobStatus === "EXPIRED";
  const isLocked = Boolean(
    jobClosed || (isScored && (input.scoreLocked || editCount >= maxEdits || leftInterviewStage))
  );
  return {
    isScored,
    editCount,
    maxEdits,
    remainingEdits: Math.max(0, maxEdits - editCount),
    isLocked,
    leftInterviewStage,
    jobClosed,
  };
}

export function formatScoreLockLabel(
  meta: Pick<RoundScoreMeta, "editCount" | "maxEdits" | "leftInterviewStage" | "jobClosed">
): string {
  if (meta.jobClosed) {
    return "Tin tuyển dụng đã đóng";
  }
  if (meta.editCount >= meta.maxEdits) {
    return `Đã khóa sửa điểm (${meta.editCount}/${meta.maxEdits})`;
  }
  if (meta.leftInterviewStage) {
    return "Đã chốt kết quả";
  }
  return "Đã khóa sửa điểm";
}
