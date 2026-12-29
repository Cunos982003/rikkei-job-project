import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { InterviewDetailModal } from "../InterviewDetailModal";
import { RoundEvaluationModal } from "../RoundEvaluationModal";
import { formatScoreLockLabel, getRoundScoreMeta } from "../roundScoreUtils";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";
import type { CompanyInterviewItem } from "@/api/endpoints/interviews.api";

function makeInterviewItem(overrides?: Partial<CompanyInterviewItem>): CompanyInterviewItem {
  return {
    scheduleId: "sched-1",
    roundId: "round-1",
    recruitmentId: "rec-1",
    jobId: "job-1",
    candidateId: "cand-1",
    candidateEmail: "candidate2@rikkeijobs.test",
    roundNo: 1,
    roundName: "Vòng 1",
    interviewerEmail: "hr1@rikkeijobs.test",
    startAt: "2026-12-24T07:00:00Z",
    endAt: "2026-12-24T08:00:00Z",
    meetUrl: "/interviews/room/sched-1",
    status: "DONE",
    reminded24hAt: null,
    reminded1hAt: null,
    roundResult: "PENDING",
    roundScore: null,
    roundNote: null,
    roundScoreEditCount: 0,
    maxRoundScoreEdits: 2,
    roundScoreLocked: false,
    recruitmentStatus: "INTERVIEW",
    recordingStatus: "NONE",
    ...overrides,
  };
}

describe("Interview round Chấm điểm / Sửa điểm workflow", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    queryClient.clear();
  });

  it("shows 'Chấm điểm' when exited room unscored, 'Sửa điểm (0/2)' when scored, and locks at 2/2", () => {
    const { rerender } = render(
      <QueryClientProvider client={queryClient}>
        <InterviewDetailModal
          item={makeInterviewItem()}
          onClose={vi.fn()}
          onOpenApplication={vi.fn()}
        />
      </QueryClientProvider>
    );

    expect(screen.getByRole("button", { name: /Chấm điểm/i })).toBeEnabled();
    expect(screen.queryByRole("button", { name: /Sửa điểm/i })).not.toBeInTheDocument();

    rerender(
      <QueryClientProvider client={queryClient}>
        <InterviewDetailModal
          item={makeInterviewItem({
            roundResult: "PASS",
            roundScore: 85,
            roundScoreEditCount: 0,
            maxRoundScoreEdits: 2,
            roundScoreLocked: false,
          })}
          onClose={vi.fn()}
          onOpenApplication={vi.fn()}
        />
      </QueryClientProvider>
    );

    expect(screen.getByRole("button", { name: /Sửa điểm \(0\/2\)/i })).toBeEnabled();

    rerender(
      <QueryClientProvider client={queryClient}>
        <InterviewDetailModal
          item={makeInterviewItem({
            roundResult: "PASS",
            roundScore: 90,
            roundScoreEditCount: 2,
            maxRoundScoreEdits: 2,
            roundScoreLocked: true,
          })}
          onClose={vi.fn()}
          onOpenApplication={vi.fn()}
        />
      </QueryClientProvider>
    );

    expect(screen.getByRole("button", { name: /Đã khóa sửa điểm \(2\/2\)/i })).toBeDisabled();
  });

  it("requires editReason when editing an already-scored round and submits editReason", async () => {
    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        recruitment: {
          id: "rec-1",
          jobId: "job-1",
          cvId: null,
          cvSnapshotUrl: null,
          coverLetter: null,
          status: "INTERVIEW",
          createdAt: "",
          updatedAt: "",
        },
        candidateId: "cand-1",
        candidateEmail: "candidate2@rikkeijobs.test",
        coverLetter: null,
        cvSnapshotUrl: null,
        score: null,
        rounds: [
          {
            id: "round-1",
            roundNo: 1,
            name: "Vòng 1",
            interviewerEmail: "hr1@rikkeijobs.test",
            scheduledAt: null,
            result: "PASS",
            score: 80,
            note: "Tốt",
            scoreEditCount: 0,
            maxScoreEdits: 2,
            scoreLocked: false,
            scoreEditHistory: [],
          },
        ],
        history: [],
      },
    });

    const updateSpy = vi.spyOn(recruitmentApi, "updateRound").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        id: "round-1",
        roundNo: 1,
        name: "Vòng 1",
        interviewerEmail: "hr1@rikkeijobs.test",
        scheduledAt: null,
        result: "PASS",
        score: 88,
        note: "Tốt",
        scoreEditCount: 1,
        maxScoreEdits: 2,
        scoreLocked: false,
        scoreEditHistory: [],
      },
    });

    const onClose = vi.fn();
    render(
      <QueryClientProvider client={queryClient}>
        <RoundEvaluationModal
          isOpen
          onClose={onClose}
          recruitmentId="rec-1"
          roundId="round-1"
          roundNo={1}
          roundName="Vòng 1"
          candidateEmail="candidate2@rikkeijobs.test"
        />
      </QueryClientProvider>
    );

    const reasonInput = await screen.findByPlaceholderText(/Nêu rõ lý do điều chỉnh/i);
    const submitBtn = screen.getByRole("button", { name: /Xác nhận sửa điểm/i });

    // Submit không có lý do -> không gọi API
    fireEvent.click(submitBtn);
    expect(updateSpy).not.toHaveBeenCalled();

    // Nhập điểm mới + lý do sửa -> gọi updateRound kèm editReason
    const scoreInput = screen.getByPlaceholderText(/Ví dụ: 85/i);
    fireEvent.change(scoreInput, { target: { value: "88" } });
    fireEvent.change(reasonInput, { target: { value: "Bổ sung điểm phản biện hệ thống" } });
    fireEvent.click(submitBtn);

    await waitFor(() =>
      expect(updateSpy).toHaveBeenCalledWith("rec-1", "round-1", {
        result: "PASS",
        score: 88,
        note: "Tốt",
        editReason: "Bổ sung điểm phản biện hệ thống",
      })
    );
  });

  it("locks round evaluation immediately when parent job is CLOSED or EXPIRED", () => {
    const closedMeta = getRoundScoreMeta({
      result: "PENDING",
      score: null,
      scoreEditCount: 0,
      maxScoreEdits: 2,
      recruitmentStatus: "INTERVIEW",
      jobStatus: "CLOSED",
    });
    expect(closedMeta.jobClosed).toBe(true);
    expect(closedMeta.isLocked).toBe(true);
    expect(formatScoreLockLabel(closedMeta)).toBe("Tin tuyển dụng đã đóng");

    const expiredMeta = getRoundScoreMeta({
      result: "PASS",
      score: 85,
      scoreEditCount: 0,
      maxScoreEdits: 2,
      recruitmentStatus: "INTERVIEW",
      jobStatus: "EXPIRED",
    });
    expect(expiredMeta.jobClosed).toBe(true);
    expect(expiredMeta.isLocked).toBe(true);
  });
});
