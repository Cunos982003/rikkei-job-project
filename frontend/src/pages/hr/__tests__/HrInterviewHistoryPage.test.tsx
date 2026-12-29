import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { HrInterviewHistoryPage } from "../HrInterviewHistoryPage";
import { hrJobsApi } from "@/api/endpoints/hrJobs.api";
import { interviewsApi, type CompanyInterviewItem } from "@/api/endpoints/interviews.api";

function makeHistoryItem(overrides: Partial<CompanyInterviewItem>): CompanyInterviewItem {
  return {
    scheduleId: "sched-1",
    roundId: "round-1",
    recruitmentId: "rec-1",
    jobId: "job-1",
    candidateId: "cand-1",
    candidateEmail: "candidate@rikkeijobs.test",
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

describe("HrInterviewHistoryPage score sync and retry video merge", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    vi.spyOn(hrJobsApi, "getMyJobs").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        items: [],
        pagination: {
          page: 0,
          size: 200,
          totalElements: 0,
          totalPages: 0,
          isFirst: true,
          isLast: true,
          hasNext: false,
          hasPrevious: false,
        },
      },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    queryClient.clear();
  });

  it("renders Chấm điểm, Sửa điểm (0/2), Đã khóa sửa điểm (2/2), Đã chốt kết quả, and smart Thử ghép lại for FAILED recording", async () => {
    vi.spyOn(interviewsApi, "listCompanyInterviewHistory").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        makeHistoryItem({
          scheduleId: "sched-unscored",
          candidateEmail: "unscored@rikkeijobs.test",
          roundResult: "PENDING",
          roundScore: null,
          recordingStatus: "FAILED",
        }),
        makeHistoryItem({
          scheduleId: "sched-editable",
          candidateEmail: "editable@rikkeijobs.test",
          roundResult: "PASS",
          roundScore: 82,
          roundScoreEditCount: 0,
          maxRoundScoreEdits: 2,
          roundScoreLocked: false,
        }),
        makeHistoryItem({
          scheduleId: "sched-locked",
          candidateEmail: "locked@rikkeijobs.test",
          roundResult: "FAIL",
          roundScore: 45,
          roundScoreEditCount: 2,
          maxRoundScoreEdits: 2,
          roundScoreLocked: true,
        }),
        makeHistoryItem({
          scheduleId: "sched-moved",
          candidateEmail: "moved@rikkeijobs.test",
          roundResult: "PASS",
          roundScore: 90,
          roundScoreEditCount: 0,
          maxRoundScoreEdits: 2,
          roundScoreLocked: true,
          recruitmentStatus: "HIRED",
        }),
      ],
    });

    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        scheduleId: "sched-unscored",
        recordingStatus: "FAILED",
        recordingDurationSeconds: null,
        recordingSizeBytes: null,
        recordedAt: null,
        uploadedSegmentsCount: 2,
      },
    });

    const finalizeSpy = vi.spyOn(interviewsApi, "finalizeRecording").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        scheduleId: "sched-unscored",
        recordingStatus: "PROCESSING",
        recordingDurationSeconds: null,
        recordingSizeBytes: null,
        recordedAt: null,
        uploadedSegmentsCount: 2,
      },
    });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/hr/interview-history"]}>
          <HrInterviewHistoryPage />
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(await screen.findByRole("button", { name: /^Chấm điểm$/i })).toBeEnabled();
    expect(screen.getByRole("button", { name: /Sửa điểm \(0\/2\)/i })).toBeEnabled();
    expect(screen.getByRole("button", { name: /Đã khóa sửa điểm \(2\/2\)/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /Đã chốt kết quả/i })).toBeDisabled();

    const retryBtn = screen.getByRole("button", { name: /Thử ghép lại/i });
    fireEvent.click(retryBtn);
    await waitFor(() => expect(finalizeSpy).toHaveBeenCalledWith("sched-unscored"));

    // Khi máy chủ và trình duyệt đều không còn đoạn nào -> không bắn POST /finalize gây lỗi 400
    finalizeSpy.mockClear();
    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        scheduleId: "sched-unscored",
        recordingStatus: "FAILED",
        recordingDurationSeconds: null,
        recordingSizeBytes: null,
        recordedAt: null,
        uploadedSegmentsCount: 0,
      },
    });
    fireEvent.click(retryBtn);
    await waitFor(() => expect(interviewsApi.getRecordingStatus).toHaveBeenCalledTimes(2));
    expect(finalizeSpy).not.toHaveBeenCalled();
  });

  it("locks scoring and retry merge using item.jobStatus === CLOSED even when hrJobs lookup is empty (>200 jobs)", async () => {
    vi.spyOn(interviewsApi, "listCompanyInterviewHistory").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        makeHistoryItem({
          scheduleId: "sched-closed-from-api",
          jobId: "job-old-outside-200",
          jobStatus: "CLOSED",
          candidateEmail: "archived@rikkeijobs.test",
          roundResult: "PENDING",
          recordingStatus: "FAILED",
        }),
      ],
    });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/hr/interview-history"]}>
          <HrInterviewHistoryPage />
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(await screen.findByText("Tin đã đóng")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Chấm điểm$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Thử ghép lại/i })).not.toBeInTheDocument();
  });
});
