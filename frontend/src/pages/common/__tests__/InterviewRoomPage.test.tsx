import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { InterviewRoomPage } from "../InterviewRoomPage";
import { interviewsApi } from "@/api/endpoints/interviews.api";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";
import * as meetLinkUtils from "@/features/interview-room/meetLinkUtils";
import type { RecorderUiState } from "@/features/interview-room/useInterviewRecorder";

const mockFinalizeAndMerge = vi.fn();
const mockLeaveRoom = vi.fn();
const mockEndRoomForAll = vi.fn();
let mockRecorderState: RecorderUiState = "recording";
let mockSegmentCount = 1;

vi.mock("@/features/interview-room/useInterviewWebRtcRoom", () => ({
  useInterviewWebRtcRoom: () => ({
    roomPhase: "in_room",
    selfPeerId: "self-1",
    localStream: null,
    screenStream: null,
    micOn: true,
    camOn: true,
    screenSharing: false,
    remotePeers: [],
    waitingPeers: [],
    chatMessages: [],
    roomError: null,
    roomRecordingActive: false,
    initPreviewDevices: vi.fn().mockResolvedValue(undefined),
    joinRoom: vi.fn(),
    leaveRoom: mockLeaveRoom,
    toggleMic: vi.fn(),
    toggleCam: vi.fn(),
    toggleScreenShare: vi.fn(),
    sendChatMessage: vi.fn(),
    admitPeer: vi.fn(),
    rejectPeer: vi.fn(),
    sendRecordingState: vi.fn(),
    endRoomForAll: mockEndRoomForAll,
  }),
}));

vi.mock("@/features/interview-room/useInterviewRecorder", () => ({
  useInterviewRecorder: () => ({
    recorderState: mockRecorderState,
    segmentCount: mockSegmentCount,
    elapsedSeconds: 42,
    finalResult: null,
    errorMessage: null,
    startRecording: vi.fn(),
    pauseRecording: vi.fn(),
    resumeRecording: vi.fn(),
    stopCurrentSegment: vi.fn(),
    finalizeAndMerge: mockFinalizeAndMerge,
    downloadRecording: vi.fn(),
  }),
}));

describe("InterviewRoomPage non-blocking leave", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    mockRecorderState = "recording";
    mockSegmentCount = 1;
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    mockFinalizeAndMerge.mockReset().mockResolvedValue({
      scheduleId: "sched-leave",
      recordingStatus: "PROCESSING",
      recordingDurationSeconds: null,
      recordingSizeBytes: null,
      recordedAt: null,
      uploadedSegmentsCount: 1,
    });
    mockLeaveRoom.mockReset();
    mockEndRoomForAll.mockReset();

    vi.spyOn(interviewsApi, "completeInterview").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: undefined as never,
    });

    vi.spyOn(interviewsApi, "getRoomAccess").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        scheduleId: "sched-leave",
        roundId: "round-1",
        recruitmentId: "rec-1",
        roundNo: 1,
        roundName: "Vòng 1",
        candidateEmail: "cand@test.com",
        interviewerEmail: "hr@test.com",
        startAt: "2026-12-28T07:00:00Z",
        endAt: "2026-12-28T08:00:00Z",
        status: "SCHEDULED",
        roleInRoom: "HOST",
        displayName: "HR Host",
        meetUrl: "/interviews/room/sched-leave",
        wsPath: "/ws/interview",
        roomToken: "token-1",
        iceServers: [],
      },
    });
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
        candidateEmail: "cand@test.com",
        coverLetter: null,
        cvSnapshotUrl: null,
        score: null,
        rounds: [],
        history: [],
      },
    });
    vi.spyOn(meetLinkUtils, "closeMeetRoomOrNavigate").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.restoreAllMocks();
    queryClient.clear();
  });

  it("calls recorder.finalizeAndMerge({ waitForProcessing: false }) when host clicks Rời phòng", async () => {
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/interviews/room/sched-leave"]}>
          <Routes>
            <Route path="/interviews/room/:scheduleId" element={<InterviewRoomPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    const leaveButton = await screen.findByRole("button", { name: /Rời phòng/i });
    fireEvent.click(leaveButton);

    await waitFor(() => {
      expect(mockFinalizeAndMerge).toHaveBeenCalledWith({ waitForProcessing: false });
    });
    expect(mockLeaveRoom).toHaveBeenCalledTimes(1);
    expect(meetLinkUtils.closeMeetRoomOrNavigate).toHaveBeenCalledTimes(1);
  });

  it.each(["ready", "processing"] as const)(
    "does NOT re-run finalizeAndMerge when host leaves with recorderState=%s even if segmentCount > 0",
    async (state) => {
      mockRecorderState = state;
      mockSegmentCount = 2;

      render(
        <QueryClientProvider client={queryClient}>
          <MemoryRouter initialEntries={["/interviews/room/sched-leave"]}>
            <Routes>
              <Route path="/interviews/room/:scheduleId" element={<InterviewRoomPage />} />
            </Routes>
          </MemoryRouter>
        </QueryClientProvider>
      );

      const leaveButton = await screen.findByRole("button", { name: /Rời phòng/i });
      fireEvent.click(leaveButton);

      await waitFor(() => {
        expect(mockLeaveRoom).toHaveBeenCalledTimes(1);
      });
      expect(mockFinalizeAndMerge).not.toHaveBeenCalled();
      expect(meetLinkUtils.closeMeetRoomOrNavigate).toHaveBeenCalledTimes(1);
    }
  );

  it.each(["ready", "processing"] as const)(
    "does NOT re-run finalizeAndMerge when host ends interview with recorderState=%s even if segmentCount > 0",
    async (state) => {
      mockRecorderState = state;
      mockSegmentCount = 3;

      render(
        <QueryClientProvider client={queryClient}>
          <MemoryRouter initialEntries={["/interviews/room/sched-leave"]}>
            <Routes>
              <Route path="/interviews/room/:scheduleId" element={<InterviewRoomPage />} />
            </Routes>
          </MemoryRouter>
        </QueryClientProvider>
      );

      const endButton = await screen.findByRole("button", { name: /Kết thúc phỏng vấn/i });
      fireEvent.click(endButton);

      await waitFor(() => {
        expect(interviewsApi.completeInterview).toHaveBeenCalledWith("sched-leave");
      });
      expect(mockEndRoomForAll).toHaveBeenCalledTimes(1);
      expect(mockFinalizeAndMerge).not.toHaveBeenCalled();
    }
  );

  it.each([
    { state: "paused" as const, segmentCount: 0 },
    { state: "uploading" as const, segmentCount: 1 },
    { state: "error" as const, segmentCount: 1 },
    { state: "idle" as const, segmentCount: 1 },
  ])(
    "still runs finalizeAndMerge({ waitForProcessing: false }) when host ends interview with recorderState=$state and segmentCount=$segmentCount",
    async ({ state, segmentCount }) => {
      mockRecorderState = state;
      mockSegmentCount = segmentCount;

      render(
        <QueryClientProvider client={queryClient}>
          <MemoryRouter initialEntries={["/interviews/room/sched-leave"]}>
            <Routes>
              <Route path="/interviews/room/:scheduleId" element={<InterviewRoomPage />} />
            </Routes>
          </MemoryRouter>
        </QueryClientProvider>
      );

      const endButton = await screen.findByRole("button", { name: /Kết thúc phỏng vấn/i });
      fireEvent.click(endButton);

      await waitFor(() => {
        expect(mockFinalizeAndMerge).toHaveBeenCalledWith({ waitForProcessing: false });
      });
      expect(interviewsApi.completeInterview).toHaveBeenCalledWith("sched-leave");
      expect(mockEndRoomForAll).toHaveBeenCalledTimes(1);
    }
  );
});
