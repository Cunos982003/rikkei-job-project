import { interviewsApi, type InterviewRecordingResult } from "@/api/endpoints/interviews.api";
import {
  clearLiveChunks,
  clearSegmentUploadFailed,
  getFailedSegmentIndices,
  listLiveChunks,
  listRecordingSegments,
  markSegmentUploadFailed,
  saveRecordingSegment,
  type StoredRecordingSegment,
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
    let localSegments: StoredRecordingSegment[] = [];
    let liveChunks: Blob[] = [];
    try {
      localSegments = await listRecordingSegments(scheduleId);
      liveChunks = await listLiveChunks(scheduleId);
    } catch {
      // Bỏ qua lỗi đọc IndexedDB (ví dụ chế độ ẩn danh) và tiếp tục dựa theo serverCount
      localSegments = [];
      liveChunks = [];
    }

    const failedIndices = getFailedSegmentIndices(scheduleId);
    for (const seg of localSegments) {
      const needsUpload =
        (seg.segmentIndex >= serverCount || failedIndices.has(seg.segmentIndex)) &&
        seg.blob.size >= 512;
      if (needsUpload) {
        try {
          await interviewsApi.uploadRecordingSegment(scheduleId, seg.segmentIndex, seg.blob);
          clearSegmentUploadFailed(scheduleId, seg.segmentIndex);
          serverCount = Math.max(serverCount, seg.segmentIndex + 1);
        } catch (err) {
          markSegmentUploadFailed(scheduleId, seg.segmentIndex);
          throw err;
        }
      }
    }

    if (liveChunks.length > 0) {
      const liveBlob = new Blob(liveChunks, { type: "video/webm" });
      if (liveBlob.size >= 512) {
        const nextSegmentIdx = localSegments.reduce(
          (maxIdx, seg) => Math.max(maxIdx, seg.segmentIndex + 1),
          serverCount
        );
        // Upload trước rồi lưu backup + xóa liveChunks sau để không mất dữ liệu hoặc nhân đôi nếu upload lỗi
        await interviewsApi.uploadRecordingSegment(scheduleId, nextSegmentIdx, liveBlob);
        await saveRecordingSegment(scheduleId, nextSegmentIdx, liveBlob);
        await clearLiveChunks(scheduleId);
        clearSegmentUploadFailed(scheduleId, nextSegmentIdx);
        serverCount = Math.max(serverCount, nextSegmentIdx + 1);
      }
    }
  }

  if (serverCount <= 0) {
    return { status: "no_segments" };
  }

  const res = await interviewsApi.finalizeRecording(scheduleId);
  return { status: "started", result: res.data };
}
