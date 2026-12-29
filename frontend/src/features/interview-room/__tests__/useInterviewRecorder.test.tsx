import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { toast } from "sonner";
import {
  interviewsApi,
  type InterviewRecordingResult,
} from "@/api/endpoints/interviews.api";
import * as recordingStorage from "@/features/interview-room/recordingStorage";
import { useInterviewRecorder } from "../useInterviewRecorder";

vi.mock("@/features/interview-room/recordingStorage", async (importOriginal) => {
  const actual =
    await importOriginal<typeof import("@/features/interview-room/recordingStorage")>();
  return {
    ...actual,
    appendLiveChunk: vi.fn(),
    clearLiveChunks: vi.fn(),
    clearRecordingSegments: vi.fn(),
    listLiveChunks: vi.fn(),
    listRecordingSegments: vi.fn(),
    saveRecordingSegment: vi.fn(),
  };
});

function makeRecordingResult(
  scheduleId: string,
  overrides?: Partial<InterviewRecordingResult>
): InterviewRecordingResult {
  return {
    scheduleId,
    recordingStatus: "READY",
    recordingDurationSeconds: 10,
    recordingSizeBytes: 2048,
    recordedAt: "2026-12-28T00:00:00Z",
    uploadedSegmentsCount: 1,
    ...overrides,
  };
}

function setupBrowserMediaMocks() {
  class FakeMediaStream {
    getTracks() {
      return [{ stop: vi.fn(), readyState: "live", id: "t1" }];
    }
    getVideoTracks() {
      return [{ stop: vi.fn(), readyState: "live", id: "v1" }];
    }
    getAudioTracks() {
      return [{ stop: vi.fn(), readyState: "live", id: "a1" }];
    }
  }

  class FakeMediaRecorder {
    static isTypeSupported = () => true;
    state: "inactive" | "recording" | "paused" = "inactive";
    mimeType = "video/webm";
    ondataavailable: ((e: { data: Blob }) => void) | null = null;
    onstop: (() => void) | null = null;
    onerror: (() => void) | null = null;
    start() {
      this.state = "recording";
    }
    pause() {
      this.state = "paused";
    }
    resume() {
      this.state = "recording";
    }
    requestData() {}
    stop() {
      this.state = "inactive";
      this.onstop?.();
    }
  }

  class FakeAudioContext {
    state = "running";
    resume = vi.fn().mockResolvedValue(undefined);
    close = vi.fn().mockResolvedValue(undefined);
    createMediaStreamDestination = () => ({
      stream: new FakeMediaStream(),
    });
    createOscillator = () => ({
      connect: vi.fn(),
      start: vi.fn(),
    });
    createGain = () => ({
      gain: { value: 0 },
      connect: vi.fn(),
    });
    createMediaStreamSource = () => ({
      connect: vi.fn(),
      disconnect: vi.fn(),
    });
  }

  vi.stubGlobal("MediaStream", FakeMediaStream);
  vi.stubGlobal("MediaRecorder", FakeMediaRecorder);
  vi.stubGlobal("AudioContext", FakeAudioContext);

  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
    fillStyle: "",
    strokeStyle: "",
    lineWidth: 1,
    font: "",
    textAlign: "left",
    textBaseline: "alphabetic",
    fillRect: vi.fn(),
    beginPath: vi.fn(),
    rect: vi.fn(),
    roundRect: vi.fn(),
    clip: vi.fn(),
    fill: vi.fn(),
    stroke: vi.fn(),
    arc: vi.fn(),
    measureText: () => ({ width: 40 }),
    fillText: vi.fn(),
    drawImage: vi.fn(),
    save: vi.fn(),
    restore: vi.fn(),
  } as unknown as CanvasRenderingContext2D);

  Object.defineProperty(HTMLCanvasElement.prototype, "captureStream", {
    configurable: true,
    value: () => new FakeMediaStream(),
  });
}

describe("useInterviewRecorder", () => {
  beforeEach(() => {
    localStorage.clear();
    setupBrowserMediaMocks();
    vi.mocked(recordingStorage.appendLiveChunk).mockResolvedValue();
    vi.mocked(recordingStorage.clearLiveChunks).mockResolvedValue();
    vi.mocked(recordingStorage.clearRecordingSegments).mockResolvedValue();
    vi.mocked(recordingStorage.listLiveChunks).mockResolvedValue([]);
    vi.mocked(recordingStorage.listRecordingSegments).mockResolvedValue([]);
    vi.mocked(recordingStorage.saveRecordingSegment).mockResolvedValue();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    localStorage.clear();
  });

  it("archives unmerged liveChunks into recordingSegments before clearing liveChunks in startRecording", async () => {
    const scheduleId = "sched-archive-live";
    const staleChunk = new Blob([new Uint8Array(1024)], { type: "video/webm" });

    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "NONE",
        uploadedSegmentsCount: 0,
      }),
    });

    // Recovery runs on mount with no liveChunks, then stale liveChunks exist when startRecording is invoked
    vi.mocked(recordingStorage.listLiveChunks)
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([staleChunk]);

    const { result } = renderHook(() =>
      useInterviewRecorder({
        scheduleId,
        enabled: true,
        selfDisplayName: "HR",
        selfIsHost: true,
        localStream: null,
        screenStream: null,
        micOn: false,
        camOn: false,
        screenSharing: false,
        remotePeers: [],
      })
    );

    await act(async () => {
      await Promise.resolve();
      await Promise.resolve();
    });

    await act(async () => {
      await result.current.startRecording();
    });

    expect(recordingStorage.saveRecordingSegment).toHaveBeenCalledTimes(1);
    expect(recordingStorage.saveRecordingSegment).toHaveBeenCalledWith(
      scheduleId,
      0,
      expect.any(Blob)
    );
    expect(recordingStorage.clearLiveChunks).toHaveBeenCalledWith(scheduleId);

    const saveOrder =
      vi.mocked(recordingStorage.saveRecordingSegment).mock.invocationCallOrder[0];
    const clearOrder = vi.mocked(recordingStorage.clearLiveChunks).mock.invocationCallOrder[0];
    expect(saveOrder).toBeLessThan(clearOrder);
  });

  it("keeps IndexedDB segments and does not emit READY/success toast when server stays PROCESSING after 150 polls", async () => {
    vi.useFakeTimers();
    const scheduleId = "sched-poll-timeout";
    const seg0 = {
      key: `${scheduleId}:0`,
      scheduleId,
      segmentIndex: 0,
      blob: new Blob([new Uint8Array(1024)], { type: "video/webm" }),
      createdAt: Date.now(),
    };

    vi.mocked(recordingStorage.listRecordingSegments).mockResolvedValue([seg0]);
    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "PROCESSING",
        uploadedSegmentsCount: 1,
      }),
    });
    vi.spyOn(interviewsApi, "finalizeRecording").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "PROCESSING",
        uploadedSegmentsCount: 1,
      }),
    });

    const successToastSpy = vi.spyOn(toast, "success");
    const infoToastSpy = vi.spyOn(toast, "info");

    const { result } = renderHook(() =>
      useInterviewRecorder({
        scheduleId,
        enabled: true,
        selfDisplayName: "HR",
        selfIsHost: true,
        localStream: null,
        screenStream: null,
        micOn: false,
        camOn: false,
        screenSharing: false,
        remotePeers: [],
      })
    );

    await act(async () => {
      await Promise.resolve();
    });

    const mergeResult = await act(async () => {
      const mergePromise = result.current.finalizeAndMerge();
      await vi.advanceTimersByTimeAsync(150 * 2000 + 500);
      return mergePromise;
    });

    expect(mergeResult).not.toBeNull();
    expect(mergeResult?.recordingStatus).toBe("PROCESSING");
    expect(recordingStorage.clearRecordingSegments).not.toHaveBeenCalled();
    expect(result.current.recorderState).not.toBe("ready");
    expect(successToastSpy).not.toHaveBeenCalledWith(
      "Đã tổng hợp video buổi phỏng vấn thành công"
    );
    expect(infoToastSpy).toHaveBeenCalled();
  });

  it("returns immediately on waitForProcessing: false while keeping recordingSegments and non-ready state", async () => {
    const scheduleId = "sched-no-wait";
    const seg0 = {
      key: `${scheduleId}:0`,
      scheduleId,
      segmentIndex: 0,
      blob: new Blob([new Uint8Array(1024)], { type: "video/webm" }),
      createdAt: Date.now(),
    };

    vi.mocked(recordingStorage.listRecordingSegments).mockResolvedValue([seg0]);
    const statusSpy = vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "PROCESSING",
        uploadedSegmentsCount: 1,
      }),
    });
    vi.spyOn(interviewsApi, "finalizeRecording").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "PROCESSING",
        uploadedSegmentsCount: 1,
      }),
    });

    const successToastSpy = vi.spyOn(toast, "success");

    const { result } = renderHook(() =>
      useInterviewRecorder({
        scheduleId,
        enabled: true,
        selfDisplayName: "HR",
        selfIsHost: true,
        localStream: null,
        screenStream: null,
        micOn: false,
        camOn: false,
        screenSharing: false,
        remotePeers: [],
      })
    );

    await act(async () => {
      await Promise.resolve();
    });
    statusSpy.mockClear();

    const mergeResult = await act(async () =>
      result.current.finalizeAndMerge({ waitForProcessing: false })
    );

    expect(mergeResult?.recordingStatus).toBe("PROCESSING");
    // Should only check status once before finalize, not enter the 150-poll loop
    expect(statusSpy).toHaveBeenCalledTimes(1);
    expect(recordingStorage.clearRecordingSegments).not.toHaveBeenCalled();
    expect(result.current.recorderState).not.toBe("ready");
    expect(result.current.recorderState).not.toBe("finalizing");
    expect(successToastSpy).not.toHaveBeenCalledWith(
      "Đã tổng hợp video buổi phỏng vấn thành công"
    );
  });

  it("re-uploads persisted failed segment indices from localStorage across reload", async () => {
    const scheduleId = "sched-persisted-failed";
    localStorage.setItem(`rikkei_failed_segments_${scheduleId}`, JSON.stringify([0]));

    const seg0 = {
      key: `${scheduleId}:0`,
      scheduleId,
      segmentIndex: 0,
      blob: new Blob([new Uint8Array(1024)], { type: "video/webm" }),
      createdAt: Date.now(),
    };
    const seg1 = {
      key: `${scheduleId}:1`,
      scheduleId,
      segmentIndex: 1,
      blob: new Blob([new Uint8Array(1024)], { type: "video/webm" }),
      createdAt: Date.now(),
    };

    vi.mocked(recordingStorage.listRecordingSegments).mockResolvedValue([seg0, seg1]);
    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "RECORDING",
        uploadedSegmentsCount: 2,
      }),
    });
    const uploadSpy = vi.spyOn(interviewsApi, "uploadRecordingSegment").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, { uploadedSegmentsCount: 2 }),
    });
    vi.spyOn(interviewsApi, "finalizeRecording").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "READY",
        uploadedSegmentsCount: 2,
      }),
    });

    const { result } = renderHook(() =>
      useInterviewRecorder({
        scheduleId,
        enabled: true,
        selfDisplayName: "HR",
        selfIsHost: true,
        localStream: null,
        screenStream: null,
        micOn: false,
        camOn: false,
        screenSharing: false,
        remotePeers: [],
      })
    );

    await act(async () => {
      await Promise.resolve();
    });

    await act(async () => {
      await result.current.finalizeAndMerge({ waitForProcessing: false });
    });

    expect(uploadSpy).toHaveBeenCalledWith(scheduleId, 0, seg0.blob);
    expect(uploadSpy).not.toHaveBeenCalledWith(scheduleId, 1, seg1.blob);
    expect(localStorage.getItem(`rikkei_failed_segments_${scheduleId}`)).toBeNull();
  });
});
