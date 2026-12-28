import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { retryInterviewRecordingMerge } from "../recordingRetryUtils";
import {
  interviewsApi,
  type InterviewRecordingResult,
} from "@/api/endpoints/interviews.api";
import * as recordingStorage from "@/features/interview-room/recordingStorage";

vi.mock("@/features/interview-room/recordingStorage", async (importOriginal) => {
  const actual =
    await importOriginal<typeof import("@/features/interview-room/recordingStorage")>();
  return {
    ...actual,
    listLiveChunks: vi.fn(),
    listRecordingSegments: vi.fn(),
    saveRecordingSegment: vi.fn(),
    clearLiveChunks: vi.fn(),
  };
});

function makeRecordingResult(
  scheduleId: string,
  overrides?: Partial<InterviewRecordingResult>
): InterviewRecordingResult {
  return {
    scheduleId,
    recordingStatus: "PROCESSING",
    recordingDurationSeconds: null,
    recordingSizeBytes: null,
    recordedAt: null,
    uploadedSegmentsCount: 1,
    ...overrides,
  };
}

describe("retryInterviewRecordingMerge", () => {
  beforeEach(() => {
    localStorage.clear();
    vi.stubGlobal("indexedDB", {});
    vi.mocked(recordingStorage.listRecordingSegments).mockResolvedValue([]);
    vi.mocked(recordingStorage.listLiveChunks).mockResolvedValue([]);
    vi.mocked(recordingStorage.saveRecordingSegment).mockResolvedValue();
    vi.mocked(recordingStorage.clearLiveChunks).mockResolvedValue();
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    localStorage.clear();
  });

  it("does NOT call clearLiveChunks if uploadRecordingSegment fails when promoting liveChunks", async () => {
    const scheduleId = "sched-upload-fail";
    const bigChunk = new Blob([new Uint8Array(1024)], { type: "video/webm" });

    vi.mocked(recordingStorage.listLiveChunks).mockResolvedValue([bigChunk]);
    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "FAILED",
        uploadedSegmentsCount: 0,
      }),
    });
    vi.spyOn(interviewsApi, "uploadRecordingSegment").mockRejectedValue(
      new Error("Network error")
    );
    const finalizeSpy = vi.spyOn(interviewsApi, "finalizeRecording");

    await expect(retryInterviewRecordingMerge(scheduleId)).rejects.toThrow("Network error");
    expect(recordingStorage.clearLiveChunks).not.toHaveBeenCalled();
    expect(finalizeSpy).not.toHaveBeenCalled();
  });

  it("does NOT call clearLiveChunks if saveRecordingSegment fails", async () => {
    const scheduleId = "sched-save-fail";
    const bigChunk = new Blob([new Uint8Array(1024)], { type: "video/webm" });

    vi.mocked(recordingStorage.listLiveChunks).mockResolvedValue([bigChunk]);
    vi.mocked(recordingStorage.saveRecordingSegment).mockRejectedValue(
      new Error("IDB quota exceeded")
    );
    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "FAILED",
        uploadedSegmentsCount: 0,
      }),
    });
    vi.spyOn(interviewsApi, "uploadRecordingSegment").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, { uploadedSegmentsCount: 1 }),
    });
    const finalizeSpy = vi.spyOn(interviewsApi, "finalizeRecording");

    await expect(retryInterviewRecordingMerge(scheduleId)).rejects.toThrow(
      "IDB quota exceeded"
    );
    expect(recordingStorage.clearLiveChunks).not.toHaveBeenCalled();
    expect(finalizeSpy).not.toHaveBeenCalled();
  });

  it("calls clearLiveChunks only after saving and uploading liveChunks succeed", async () => {
    const scheduleId = "sched-ok";
    const bigChunk = new Blob([new Uint8Array(1024)], { type: "video/webm" });
    const storedSegments: recordingStorage.StoredRecordingSegment[] = [];

    vi.mocked(recordingStorage.listLiveChunks).mockResolvedValue([bigChunk]);
    vi.mocked(recordingStorage.saveRecordingSegment).mockImplementation(
      async (sid, segmentIndex, blob) => {
        storedSegments.push({
          key: `${sid}:${segmentIndex}`,
          scheduleId: sid,
          segmentIndex,
          blob,
          createdAt: Date.now(),
        });
      }
    );
    vi.mocked(recordingStorage.listRecordingSegments).mockImplementation(
      async () => storedSegments
    );
    vi.spyOn(interviewsApi, "getRecordingStatus").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "FAILED",
        uploadedSegmentsCount: 0,
      }),
    });
    const uploadSpy = vi.spyOn(interviewsApi, "uploadRecordingSegment").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, { uploadedSegmentsCount: 1 }),
    });
    const finalizeSpy = vi.spyOn(interviewsApi, "finalizeRecording").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: makeRecordingResult(scheduleId, {
        recordingStatus: "PROCESSING",
        uploadedSegmentsCount: 1,
      }),
    });

    const outcome = await retryInterviewRecordingMerge(scheduleId);

    expect(outcome.status).toBe("started");
    expect(uploadSpy).toHaveBeenCalledTimes(1);
    expect(recordingStorage.saveRecordingSegment).toHaveBeenCalledTimes(1);
    expect(recordingStorage.clearLiveChunks).toHaveBeenCalledWith(scheduleId);
    expect(uploadSpy.mock.invocationCallOrder[0]).toBeLessThan(
      vi.mocked(recordingStorage.clearLiveChunks).mock.invocationCallOrder[0]
    );
    expect(finalizeSpy).toHaveBeenCalledWith(scheduleId);
  });

  it("re-uploads persisted failed segment indices even when serverCount is higher", async () => {
    const scheduleId = "sched-failed-idx";
    localStorage.setItem(`rikkei_failed_segments_${scheduleId}`, JSON.stringify([0]));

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
        recordingStatus: "FAILED",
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
      data: makeRecordingResult(scheduleId, { uploadedSegmentsCount: 2 }),
    });

    await retryInterviewRecordingMerge(scheduleId);

    expect(uploadSpy).toHaveBeenCalledWith(scheduleId, 0, seg0.blob);
    expect(localStorage.getItem(`rikkei_failed_segments_${scheduleId}`)).toBeNull();
  });
});
