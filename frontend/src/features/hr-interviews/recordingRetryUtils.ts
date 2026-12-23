import { interviewsApi, type InterviewRecordingResult } from "@/api/endpoints/interviews.api";
import {
  clearLiveChunks,
  listLiveChunks,
  listRecordingSegments,
  saveRecordingSegment,
} from "@/features/interview-room/recordingStorage";

export interface RetryMergeOutcome {
  status: "started" | "no_segments";
  result?: InterviewRecordingResult;
}

/**
 * Kiểm tra đoạn ghi hình trên máy chủ và khôi phục từ IndexedDB trình duyệt (nếu còn)
 * trước khi gọi /recordings/finalize để tránh gửi request 400 vô ích.
 */
export async function retryInterviewRecordingMerge(scheduleId: string): Promise<RetryMergeOutcome> {
  let serverCount = 0;
  try {
    const statusRes = await interviewsApi.getRecordingStatus(scheduleId);
    serverCount = statusRes.data?.uploadedSegmentsCount ?? 0;
  } catch {
    serverCount = 0;
  }

  // Nếu máy chủ chưa có đoạn nào (hoặc mất do restart), thử khôi phục từ IndexedDB của trình duyệt
  if (typeof indexedDB !== "undefined") {
    try {
      const liveChunks = await listLiveChunks(scheduleId);
      if (liveChunks.length > 0) {
        const liveBlob = new Blob(liveChunks, { type: "video/webm" });
        if (liveBlob.size >= 512) {
          await saveRecordingSegment(scheduleId, serverCount, liveBlob);
          await clearLiveChunks(scheduleId);
        }
      }

      const localSegments = await listRecordingSegments(scheduleId);
      for (const seg of localSegments) {
        if (seg.segmentIndex >= serverCount && seg.blob.size >= 512) {
          await interviewsApi.uploadRecordingSegment(scheduleId, seg.segmentIndex, seg.blob);
          serverCount = Math.max(serverCount, seg.segmentIndex + 1);
        }
      }
    } catch {
      // Bỏ qua lỗi IndexedDB (ví dụ chế độ ẩn danh) và tiếp tục dựa theo serverCount
    }
  }

  if (serverCount <= 0) {
    return { status: "no_segments" };
  }

  const res = await interviewsApi.finalizeRecording(scheduleId);
  return { status: "started", result: res.data };
}
