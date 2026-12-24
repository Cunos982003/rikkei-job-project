import { afterEach, describe, expect, it, vi } from "vitest";
import { act, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { InterviewRecordingPlayerModal } from "../InterviewRecordingPlayerModal";
import {
  interviewsApi,
  type CompanyInterviewItem,
} from "@/api/endpoints/interviews.api";

function makeProcessingItem(): CompanyInterviewItem {
  return {
    scheduleId: "sched-proc-1",
    roundId: "round-1",
    recruitmentId: "rec-1",
    jobId: "job-1",
    candidateId: "cand-1",
    candidateEmail: "candidate2@rikkeijobs.test",
    roundNo: 4,
    roundName: "Vòng 4 - Kỹ thuật",
    interviewerEmail: "hr1@rikkeijobs.test",
    startAt: "2026-12-25T02:00:00Z",
    endAt: "2026-12-25T03:00:00Z",
    meetUrl: "/interviews/room/sched-proc-1",
    status: "DONE",
    reminded24hAt: null,
    reminded1hAt: null,
    roundResult: "PENDING",
    roundScore: null,
    roundNote: null,
    recordingStatus: "PROCESSING",
    recordingDurationSeconds: null,
    recordingSizeBytes: null,
  };
}

describe("InterviewRecordingPlayerModal auto-refresh from PROCESSING to READY", () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it("polls recording status while PROCESSING and loads stream immediately upon READY", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });

    const statusSpy = vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        scheduleId: "sched-proc-1",
        recordingStatus: "READY",
        recordingDurationSeconds: 148,
        recordingSizeBytes: 10_485_760,
        recordedAt: "2026-12-25T03:01:00Z",
        uploadedSegmentsCount: 0,
      },
    });
    vi.spyOn(interviewsApi, "getRecordingStreamToken").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: { streamToken: "tok-123", expiresInSeconds: 900 },
    });
    vi.spyOn(interviewsApi, "listRecordings").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: "rec-ver-1",
          scheduleId: "sched-proc-1",
          versionNo: 1,
          durationSeconds: 148,
          sizeBytes: 10_485_760,
          recordedAt: "2026-12-25T03:01:00Z",
        },
      ],
    });
    vi.spyOn(interviewsApi, "buildRecordingStreamUrl").mockReturnValue(
      "/api/v1/interviews/sched-proc-1/recording?streamToken=tok-123"
    );

    render(
      <QueryClientProvider client={queryClient}>
        <InterviewRecordingPlayerModal
          isOpen={true}
          item={makeProcessingItem()}
          jobTitle="IT-05 Backend Engineer"
          onClose={() => {}}
        />
      </QueryClientProvider>
    );

    expect(
      screen.getByText(/Video buổi phỏng vấn đang được hệ thống xử lý và ghép nối/i)
    ).toBeInTheDocument();

    await act(async () => {
      await vi.advanceTimersByTimeAsync(2600);
    });

    await waitFor(() => expect(statusSpy).toHaveBeenCalledWith("sched-proc-1"));
    expect(await screen.findByRole("button", { name: /Tải video về máy/i })).toBeEnabled();
    expect(screen.getByText("02:28")).toBeInTheDocument();
  });
});
