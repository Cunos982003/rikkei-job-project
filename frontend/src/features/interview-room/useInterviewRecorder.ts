import { useCallback, useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import {
  interviewsApi,
  type InterviewRecordingResult,
} from "@/api/endpoints/interviews.api";
import {
  appendLiveChunk,
  clearAllFailedSegments,
  clearLiveChunks,
  clearRecordingSegments,
  clearSegmentUploadFailed,
  getFailedSegmentIndices,
  listLiveChunks,
  listRecordingSegments,
  markSegmentUploadFailed,
  saveRecordingSegment,
} from "./recordingStorage";
import { saveBlobWithFilePicker } from "./fileDownload";
import type { RoomChatMessage, RoomPeerInfo } from "./useInterviewWebRtcRoom";
import { shouldToastInCatch } from "@/utils/jobSafety";

export type RecorderUiState =
  | "idle"
  | "recording"
  | "paused"
  | "uploading"
  | "finalizing"
  | "processing"
  | "ready"
  | "error";

interface RemotePeerInput {
  info: RoomPeerInfo;
  stream: MediaStream | null;
  screenStream?: MediaStream | null;
}

interface UseInterviewRecorderParams {
  scheduleId: string | undefined;
  enabled: boolean;
  selfDisplayName: string;
  selfIsHost: boolean;
  localStream: MediaStream | null;
  screenStream: MediaStream | null;
  micOn: boolean;
  camOn: boolean;
  screenSharing: boolean;
  remotePeers: RemotePeerInput[];
  chatMessages?: RoomChatMessage[];
  selfPeerId?: string | null;
  onRecordingStateChange?: (active: boolean) => void;
}

interface MixerParticipant {
  id: string;
  label: string;
  roleLabel: string;
  stream: MediaStream | null;
  camOn: boolean;
  screenSharing: boolean;
}

const CANVAS_WIDTH = 1280;
const CANVAS_HEIGHT = 720;

function collectMediaRecorderBlob(rec: MediaRecorder, chunks: Blob[]): Promise<Blob> {
  const mime = rec.mimeType || "video/webm";
  if (rec.state === "inactive") {
    return Promise.resolve(new Blob(chunks, { type: mime }));
  }
  return new Promise<Blob>((resolve) => {
    const finish = () => resolve(new Blob(chunks, { type: mime }));
    rec.onstop = finish;
    rec.onerror = finish;
    if (rec.state === "recording") {
      try {
        rec.requestData();
      } catch {
        // Ignore requestData errors on browsers that flush on stop
      }
    }
    try {
      rec.stop();
    } catch {
      finish();
    }
  });
}

function pickSupportedMimeType(): string {
  const candidates = [
    "video/webm;codecs=vp8,opus",
    "video/webm;codecs=vp9,opus",
    "video/webm",
  ];
  for (const mime of candidates) {
    if (typeof MediaRecorder !== "undefined" && MediaRecorder.isTypeSupported(mime)) {
      return mime;
    }
  }
  return "";
}

function drawCoverOrContain(
  ctx: CanvasRenderingContext2D,
  video: HTMLVideoElement,
  x: number,
  y: number,
  w: number,
  h: number,
  contain: boolean
) {
  const vw = video.videoWidth;
  const vh = video.videoHeight;
  if (!vw || !vh) return;
  const scale = contain ? Math.min(w / vw, h / vh) : Math.max(w / vw, h / vh);
  const dw = vw * scale;
  const dh = vh * scale;
  const dx = x + (w - dw) / 2;
  const dy = y + (h - dh) / 2;
  ctx.save();
  ctx.beginPath();
  ctx.rect(x, y, w, h);
  ctx.clip();
  ctx.drawImage(video, dx, dy, dw, dh);
  ctx.restore();
}

export function useInterviewRecorder({
  scheduleId,
  enabled,
  selfDisplayName,
  selfIsHost,
  localStream,
  screenStream,
  micOn,
  camOn,
  screenSharing,
  remotePeers,
  chatMessages = [],
  selfPeerId = null,
  onRecordingStateChange,
}: UseInterviewRecorderParams) {
  const [recorderState, setRecorderState] = useState<RecorderUiState>("idle");
  const [segmentCount, setSegmentCount] = useState(0);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [finalResult, setFinalResult] = useState<InterviewRecordingResult | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const canvasStreamRef = useRef<MediaStream | null>(null);
  const drawTimerRef = useRef<number | null>(null);
  const drawWorkerRef = useRef<{ worker: Worker; url: string } | null>(null);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const audioDestRef = useRef<MediaStreamAudioDestinationNode | null>(null);
  const audioSourcesRef = useRef<Map<string, { trackId: string; node: MediaStreamAudioSourceNode }>>(
    new Map()
  );
  const videoElsRef = useRef<Map<string, { stream: MediaStream; el: HTMLVideoElement }>>(new Map());

  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const liveChunkIndexRef = useRef(0);
  const recoveredScheduleRef = useRef<string | null>(null);
  const nextSegmentIndexRef = useRef(0);
  const inFlightStopPromiseRef = useRef<Promise<boolean> | null>(null);
  const uploadQueueRef = useRef<Promise<void>>(Promise.resolve());
  const failedSegmentIndicesRef = useRef<Set<number>>(new Set());
  const inFlightRotatePromiseRef = useRef<Promise<void> | null>(null);
  const elapsedRef = useRef(0);
  const accumulatedElapsedMsRef = useRef(0);
  const participantsRef = useRef<MixerParticipant[]>([]);
  const audioStreamsRef = useRef<Array<{ key: string; stream: MediaStream | null }>>([]);
  const chatMessagesRef = useRef<RoomChatMessage[]>([]);
  const selfPeerIdRef = useRef<string | null>(null);

  useEffect(() => {
    chatMessagesRef.current = chatMessages;
    selfPeerIdRef.current = selfPeerId;
  }, [chatMessages, selfPeerId]);

  useEffect(() => {
    if (!scheduleId) {
      failedSegmentIndicesRef.current = new Set();
      return;
    }
    failedSegmentIndicesRef.current = getFailedSegmentIndices(scheduleId);
  }, [scheduleId]);

  const recordSegmentUploadFailure = useCallback(
    (targetScheduleId: string, segmentIndex: number) => {
      failedSegmentIndicesRef.current.add(segmentIndex);
      markSegmentUploadFailed(targetScheduleId, segmentIndex);
    },
    []
  );

  const recordSegmentUploadSuccess = useCallback(
    (targetScheduleId: string, segmentIndex: number) => {
      failedSegmentIndicesRef.current.delete(segmentIndex);
      clearSegmentUploadFailed(targetScheduleId, segmentIndex);
    },
    []
  );

  useEffect(() => {
    const list: MixerParticipant[] = [
      ...(screenSharing && screenStream
        ? [
            {
              id: "self-screen",
              label: `${selfDisplayName || "HR"} • Màn hình chia sẻ`,
              roleLabel: "Trình chiếu",
              stream: screenStream,
              camOn: true,
              screenSharing: true,
            },
          ]
        : []),
      {
        id: "self",
        label: selfDisplayName || "HR",
        roleLabel: selfIsHost ? "Host" : "Ứng viên",
        stream: localStream,
        camOn,
        screenSharing: false,
      },
      ...remotePeers.flatMap((p): MixerParticipant[] => {
        const items: MixerParticipant[] = [];
        if (p.info.screenSharing && (p.screenStream || p.stream)) {
          items.push({
            id: `${p.info.peerId}-screen`,
            label: `${p.info.displayName} • Màn hình chia sẻ`,
            roleLabel: "Trình chiếu",
            stream: p.screenStream ?? p.stream,
            camOn: true,
            screenSharing: true,
          });
        }
        // Only add separate camera tile when not already mapped onto p.stream fallback screen
        if (!p.info.screenSharing || p.screenStream) {
          items.push({
            id: p.info.peerId,
            label: p.info.displayName,
            roleLabel: p.info.roleInRoom === "HOST" ? "Host" : "Ứng viên",
            stream: p.stream,
            camOn: p.info.camOn,
            screenSharing: false,
          });
        }
        return items;
      }),
    ];
    participantsRef.current = list;

    audioStreamsRef.current = [
      { key: "self", stream: micOn ? localStream : null },
      ...remotePeers.map((p) => ({ key: p.info.peerId, stream: p.stream })),
    ];
  }, [
    selfDisplayName,
    selfIsHost,
    localStream,
    screenStream,
    micOn,
    camOn,
    screenSharing,
    remotePeers,
  ]);

  // Sync audio tracks into AudioContext mixer while recording
  const syncAudioSources = useCallback(() => {
    const ctx = audioCtxRef.current;
    const dest = audioDestRef.current;
    if (!ctx || !dest) return;

    const activeKeys = new Set<string>();
    for (const entry of audioStreamsRef.current) {
      const audioTrack = entry.stream?.getAudioTracks()[0];
      if (!audioTrack || audioTrack.readyState !== "live") {
        continue;
      }
      activeKeys.add(entry.key);
      const existing = audioSourcesRef.current.get(entry.key);
      if (existing && existing.trackId === audioTrack.id) {
        continue;
      }
      if (existing) {
        existing.node.disconnect();
        audioSourcesRef.current.delete(entry.key);
      }
      try {
        const singleTrackStream = new MediaStream([audioTrack]);
        const node = ctx.createMediaStreamSource(singleTrackStream);
        node.connect(dest);
        audioSourcesRef.current.set(entry.key, { trackId: audioTrack.id, node });
      } catch {
        // Ignore stream source errors
      }
    }

    for (const [key, existing] of audioSourcesRef.current.entries()) {
      if (!activeKeys.has(key)) {
        existing.node.disconnect();
        audioSourcesRef.current.delete(key);
      }
    }
  }, []);

  useEffect(() => {
    if (recorderState === "recording" || recorderState === "paused") {
      syncAudioSources();
    }
  }, [recorderState, localStream, micOn, remotePeers, syncAudioSources]);

  useEffect(() => {
    if (recorderState !== "recording") return;
    const activeStartedAt = Date.now();
    const updateWallClock = () => {
      const totalSeconds = Math.floor(
        (accumulatedElapsedMsRef.current + (Date.now() - activeStartedAt)) / 1000
      );
      elapsedRef.current = totalSeconds;
      setElapsedSeconds(totalSeconds);
    };
    updateWallClock();
    const id = window.setInterval(updateWallClock, 1000);
    return () => {
      const elapsedDelta = Math.max(0, Date.now() - activeStartedAt);
      accumulatedElapsedMsRef.current += elapsedDelta;
      elapsedRef.current = Math.floor(accumulatedElapsedMsRef.current / 1000);
      window.clearInterval(id);
    };
  }, [recorderState]);

  const getOrCreateVideoEl = useCallback((id: string, stream: MediaStream | null): HTMLVideoElement | null => {
    if (!stream || stream.getVideoTracks().length === 0) {
      return null;
    }
    const existing = videoElsRef.current.get(id);
    if (existing && existing.stream === stream) {
      return existing.el;
    }
    if (existing) {
      existing.el.srcObject = null;
    }
    const el = document.createElement("video");
    el.muted = true;
    el.playsInline = true;
    el.autoplay = true;
    el.srcObject = stream;
    void el.play().catch(() => {});
    videoElsRef.current.set(id, { stream, el });
    return el;
  }, []);

  const drawMixerFrame = useCallback(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    if (!ctx) return;

    ctx.fillStyle = "#0f1014";
    ctx.fillRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);

    const participants = participantsRef.current;
    const sharing = participants.find((p) => p.screenSharing && p.stream);
    if (sharing) {
      ctx.fillStyle = "#eef1f6";
      ctx.fillRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);
    }

    const drawRoundedBox = (
      rx: number,
      ry: number,
      rw: number,
      rh: number,
      radius: number,
      fill: string,
      stroke: string
    ) => {
      ctx.beginPath();
      if (typeof ctx.roundRect === "function") {
        ctx.roundRect(rx, ry, rw, rh, radius);
      } else {
        ctx.rect(rx, ry, rw, rh);
      }
      ctx.fillStyle = fill;
      ctx.fill();
      ctx.strokeStyle = stroke;
      ctx.lineWidth = 1.5;
      ctx.stroke();
    };

    const drawTile = (
      p: MixerParticipant,
      x: number,
      y: number,
      w: number,
      h: number,
      contain: boolean,
      lightTheme = false
    ) => {
      ctx.save();
      ctx.beginPath();
      if (typeof ctx.roundRect === "function") {
        ctx.roundRect(x, y, w, h, lightTheme ? 12 : 8);
      } else {
        ctx.rect(x, y, w, h);
      }
      ctx.clip();

      drawRoundedBox(
        x,
        y,
        w,
        h,
        lightTheme ? 12 : 8,
        p.screenSharing && lightTheme ? "#111827" : lightTheme ? "#ffffff" : "#18191e",
        lightTheme ? "#cbd5e1" : "rgba(255,255,255,0.12)"
      );

      const videoEl = getOrCreateVideoEl(p.id, p.stream);
      const hasVideo = Boolean(videoEl && videoEl.videoWidth > 0 && (p.camOn || p.screenSharing));
      if (hasVideo && videoEl) {
        drawCoverOrContain(ctx, videoEl, x, y, w, h, contain);
      } else {
        const avatarRadius = Math.min(34, Math.max(20, Math.floor(Math.min(w, h) * 0.19)));
        ctx.fillStyle = lightTheme ? "#e2e8f0" : "rgba(255,255,255,0.12)";
        ctx.beginPath();
        ctx.arc(x + w / 2, y + h / 2 - 8, avatarRadius, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = lightTheme ? "#334155" : "#ffffff";
        ctx.font = `bold ${Math.max(16, Math.floor(avatarRadius * 0.72))}px sans-serif`;
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText((p.label || "U").charAt(0).toUpperCase(), x + w / 2, y + h / 2 - 8);
      }

      // Place screen-share badge at top-left so HTML5 <video> bottom controls never obscure it
      const tag = p.screenSharing ? p.label : p.label;
      ctx.font = "600 12px sans-serif";
      const metrics = ctx.measureText(tag);
      const pillW = Math.min(Math.max(56, w - 16), metrics.width + 16);
      const pillY = p.screenSharing ? y + 10 : Math.max(y + 6, y + h - 30);
      ctx.fillStyle = p.screenSharing ? "rgba(15,23,42,0.78)" : lightTheme ? "rgba(15,23,42,0.72)" : "rgba(0,0,0,0.72)";
      ctx.fillRect(x + 8, pillY, pillW, 22);
      ctx.fillStyle = "#ffffff";
      ctx.textAlign = "left";
      ctx.textBaseline = "middle";
      ctx.fillText(tag, x + 16, pillY + 11, pillW - 14);
      ctx.restore();
    };

    if (sharing) {
      const others = participants.filter((p) => p.id !== sharing.id);
      if (others.length === 0) {
        drawTile(sharing, 12, 12, CANVAS_WIDTH - 24, CANVAS_HEIGHT - 24, true, true);
      } else {
        const mainW = 1020;
        drawTile(sharing, 12, 12, mainW, CANVAS_HEIGHT - 24, true, true);
        const sideX = 12 + mainW + 12;
        const sideW = CANVAS_WIDTH - sideX - 12;
        const visibleOthers = others.slice(0, 4);
        const gap = 12;
        const aspectTileH = Math.round((sideW * 2) / 3);
        const maxPerTileH = Math.floor((CANVAS_HEIGHT - 24 - (visibleOthers.length - 1) * gap) / visibleOthers.length);
        const tileH = Math.min(aspectTileH, maxPerTileH);
        const totalStackH = visibleOthers.length * tileH + (visibleOthers.length - 1) * gap;
        const startY = Math.max(12, Math.floor((CANVAS_HEIGHT - totalStackH) / 2));
        visibleOthers.forEach((p, idx) => {
          drawTile(p, sideX, startY + idx * (tileH + gap), sideW, tileH, false, true);
        });
      }
      return;
    }

    const visible = participants.slice(0, 4);
    if (visible.length === 1) {
      drawTile(visible[0], 8, 8, CANVAS_WIDTH - 16, CANVAS_HEIGHT - 16, false);
    } else if (visible.length === 2) {
      const halfW = (CANVAS_WIDTH - 24) / 2;
      drawTile(visible[0], 8, 8, halfW, CANVAS_HEIGHT - 16, false);
      drawTile(visible[1], 16 + halfW, 8, halfW, CANVAS_HEIGHT - 16, false);
    } else {
      const halfW = (CANVAS_WIDTH - 24) / 2;
      const halfH = (CANVAS_HEIGHT - 24) / 2;
      visible.forEach((p, idx) => {
        const col = idx % 2;
        const row = Math.floor(idx / 2);
        drawTile(p, 8 + col * (halfW + 8), 8 + row * (halfH + 8), halfW, halfH, false);
      });
    }
  }, [getOrCreateVideoEl]);

  const cleanupMixer = useCallback(() => {
    if (drawTimerRef.current !== null) {
      window.clearInterval(drawTimerRef.current);
      drawTimerRef.current = null;
    }
    if (drawWorkerRef.current) {
      drawWorkerRef.current.worker.terminate();
      URL.revokeObjectURL(drawWorkerRef.current.url);
      drawWorkerRef.current = null;
    }
    for (const existing of audioSourcesRef.current.values()) {
      existing.node.disconnect();
    }
    audioSourcesRef.current.clear();
    if (audioCtxRef.current) {
      void audioCtxRef.current.close().catch(() => {});
      audioCtxRef.current = null;
    }
    if (audioDestRef.current) {
      audioDestRef.current.stream.getTracks().forEach((t) => t.stop());
      audioDestRef.current = null;
    }
    if (canvasStreamRef.current) {
      canvasStreamRef.current.getTracks().forEach((t) => t.stop());
      canvasStreamRef.current = null;
    }
    for (const entry of videoElsRef.current.values()) {
      entry.el.srcObject = null;
    }
    videoElsRef.current.clear();
  }, []);

  const startRecording = useCallback(
    async (options?: { silent?: boolean; reuseMixer?: boolean }) => {
      if (!enabled || !scheduleId) return;
      if (mediaRecorderRef.current && mediaRecorderRef.current.state !== "inactive") {
        return;
      }
      setErrorMessage(null);

      try {
        const canReuseMixer =
          Boolean(options?.reuseMixer) &&
          Boolean(canvasRef.current) &&
          Boolean(audioCtxRef.current && audioCtxRef.current.state !== "closed") &&
          Boolean(audioDestRef.current) &&
          Boolean(canvasStreamRef.current?.getVideoTracks().some((t) => t.readyState === "live"));

        let canvasStream = canReuseMixer ? canvasStreamRef.current : null;
        let audioDest = canReuseMixer ? audioDestRef.current : null;

        if (!canReuseMixer || !canvasStream || !audioDest) {
          let canvas = canvasRef.current;
          if (!canvas) {
            canvas = document.createElement("canvas");
            canvas.width = CANVAS_WIDTH;
            canvas.height = CANVAS_HEIGHT;
            canvasRef.current = canvas;
          }

          const AudioCtx =
            window.AudioContext ||
            (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
          const audioCtx = new AudioCtx();
          if (audioCtx.state === "suspended") {
            await audioCtx.resume();
          }
          audioDest = audioCtx.createMediaStreamDestination();

          // Keep a silent anchor so audio track stays live even when all mics are muted
          const osc = audioCtx.createOscillator();
          const gain = audioCtx.createGain();
          gain.gain.value = 0;
          osc.connect(gain);
          gain.connect(audioDest);
          osc.start();

          audioCtxRef.current = audioCtx;
          audioDestRef.current = audioDest;
          syncAudioSources();

          drawMixerFrame();
          if (drawTimerRef.current !== null) {
            window.clearInterval(drawTimerRef.current);
            drawTimerRef.current = null;
          }
          if (drawWorkerRef.current) {
            drawWorkerRef.current.worker.terminate();
            URL.revokeObjectURL(drawWorkerRef.current.url);
            drawWorkerRef.current = null;
          }
          // Prefer Web Worker ticker so background-tab screen sharing does not stall canvas painting at <= 1 fps
          let workerStarted = false;
          if (typeof Worker !== "undefined" && typeof URL.createObjectURL === "function") {
            try {
              const workerScript = new Blob(
                ["const id = setInterval(() => postMessage(0), 50); self.onclose = () => clearInterval(id);"],
                { type: "application/javascript" }
              );
              const workerUrl = URL.createObjectURL(workerScript);
              const worker = new Worker(workerUrl);
              worker.onmessage = () => drawMixerFrame();
              drawWorkerRef.current = { worker, url: workerUrl };
              workerStarted = true;
            } catch {
              workerStarted = false;
            }
          }
          if (!workerStarted) {
            drawTimerRef.current = window.setInterval(drawMixerFrame, 50);
          }

          canvasStream = canvas.captureStream(20);
          canvasStreamRef.current = canvasStream;
        }

        const mixedStream = new MediaStream([
          ...canvasStream.getVideoTracks(),
          ...audioDest.stream.getAudioTracks(),
        ]);

        const mimeType = pickSupportedMimeType();
        const recorder = mimeType
          ? new MediaRecorder(mixedStream, { mimeType, videoBitsPerSecond: 1_200_000 })
          : new MediaRecorder(mixedStream);

        chunksRef.current = [];
        liveChunkIndexRef.current = 0;
        const staleLiveChunks = await listLiveChunks(scheduleId);
        if (staleLiveChunks.length > 0) {
          const archivedBlob = new Blob(staleLiveChunks, { type: "video/webm" });
          if (archivedBlob.size > 0) {
            const existingSegments = await listRecordingSegments(scheduleId);
            const archiveIndex = existingSegments.reduce(
              (maxIdx, seg) => Math.max(maxIdx, seg.segmentIndex + 1),
              nextSegmentIndexRef.current
            );
            await saveRecordingSegment(scheduleId, archiveIndex, archivedBlob);
            recordSegmentUploadFailure(scheduleId, archiveIndex);
            nextSegmentIndexRef.current = archiveIndex + 1;
            setSegmentCount((c) => Math.max(c, archiveIndex + 1));
          }
        }
        await clearLiveChunks(scheduleId);
        localStorage.setItem(`rikkei_meet_rec_active_${scheduleId}`, String(Date.now()));

        recorder.ondataavailable = (event) => {
          if (event.data && event.data.size > 0) {
            chunksRef.current.push(event.data);
            const chunkIdx = liveChunkIndexRef.current;
            liveChunkIndexRef.current += 1;
            void appendLiveChunk(scheduleId, chunkIdx, event.data);
          }
        };

        recorder.start(2000);
        mediaRecorderRef.current = recorder;
        setRecorderState("recording");
        if (!options?.silent) {
          onRecordingStateChange?.(true);
          toast.success("Đã bắt đầu ghi hình buổi phỏng vấn");
        }
      } catch (err) {
        cleanupMixer();
        const msg = err instanceof Error ? err.message : "Không thể khởi động trình ghi hình";
        setErrorMessage(msg);
        setRecorderState("error");
        if (shouldToastInCatch(err)) {
          toast.error(msg);
        }
      }
    },
    [
      cleanupMixer,
      drawMixerFrame,
      enabled,
      onRecordingStateChange,
      recordSegmentUploadFailure,
      scheduleId,
      syncAudioSources,
    ]
  );

  const pauseRecording = useCallback(() => {
    const rec = mediaRecorderRef.current;
    if (rec && rec.state === "recording") {
      rec.pause();
      setRecorderState("paused");
    }
  }, []);

  const resumeRecording = useCallback(() => {
    const rec = mediaRecorderRef.current;
    if (rec && rec.state === "paused") {
      rec.resume();
      setRecorderState("recording");
    }
  }, []);

  const enqueueSegmentUpload = useCallback(
    (
      targetScheduleId: string,
      segmentIndex: number,
      blob: Blob,
      notifyOnSuccess: boolean
    ): Promise<boolean> => {
      const nextUpload = uploadQueueRef.current
        .catch(() => undefined)
        .then(async (): Promise<boolean> => {
          try {
            await interviewsApi.uploadRecordingSegment(targetScheduleId, segmentIndex, blob);
            recordSegmentUploadSuccess(targetScheduleId, segmentIndex);
            if (notifyOnSuccess) {
              toast.success(`Đã lưu đoạn ghi hình #${segmentIndex + 1}`);
            }
            return true;
          } catch {
            recordSegmentUploadFailure(targetScheduleId, segmentIndex);
            return false;
          }
        });
      uploadQueueRef.current = nextUpload.then(() => undefined);
      return nextUpload;
    },
    [recordSegmentUploadFailure, recordSegmentUploadSuccess]
  );

  const captureCurrentSegment = useCallback(
    async (options: { keepMixer: boolean }): Promise<{ segmentIndex: number; blob: Blob } | null> => {
      const rec = mediaRecorderRef.current;
      if (!rec || rec.state === "inactive" || !scheduleId) {
        return null;
      }

      const blob = await collectMediaRecorderBlob(rec, chunksRef.current);
      mediaRecorderRef.current = null;
      chunksRef.current = [];
      if (!options.keepMixer) {
        cleanupMixer();
        localStorage.removeItem(`rikkei_meet_rec_active_${scheduleId}`);
      }

      if (blob.size < 512) {
        await clearLiveChunks(scheduleId);
        return null;
      }

      const segmentIndex = nextSegmentIndexRef.current;
      nextSegmentIndexRef.current += 1;
      await saveRecordingSegment(scheduleId, segmentIndex, blob);
      await clearLiveChunks(scheduleId);
      setSegmentCount((c) => c + 1);
      return { segmentIndex, blob };
    },
    [cleanupMixer, scheduleId]
  );

  const rotateCurrentSegment = useCallback(async () => {
    if (!enabled || !scheduleId || inFlightRotatePromiseRef.current || inFlightStopPromiseRef.current) {
      return inFlightRotatePromiseRef.current ?? undefined;
    }
    const rec = mediaRecorderRef.current;
    if (!rec || rec.state !== "recording") {
      return;
    }

    const task = (async () => {
      const captured = await captureCurrentSegment({ keepMixer: true });
      await startRecording({ silent: true, reuseMixer: true });
      if (captured) {
        void enqueueSegmentUpload(scheduleId, captured.segmentIndex, captured.blob, true);
      }
    })();

    inFlightRotatePromiseRef.current = task;
    try {
      await task;
    } finally {
      if (inFlightRotatePromiseRef.current === task) {
        inFlightRotatePromiseRef.current = null;
      }
    }
  }, [captureCurrentSegment, enabled, enqueueSegmentUpload, scheduleId, startRecording]);

  const stopCurrentSegment = useCallback(async (): Promise<boolean> => {
    if (inFlightRotatePromiseRef.current) {
      await inFlightRotatePromiseRef.current;
    }
    if (inFlightStopPromiseRef.current) {
      return inFlightStopPromiseRef.current;
    }
    const rec = mediaRecorderRef.current;
    if (!rec || rec.state === "inactive" || !scheduleId) {
      return false;
    }

    const task = (async (): Promise<boolean> => {
      setRecorderState("uploading");
      onRecordingStateChange?.(false);

      const captured = await captureCurrentSegment({ keepMixer: false });
      if (!captured) {
        await uploadQueueRef.current;
        setRecorderState("idle");
        return false;
      }

      const uploadSuccess = await enqueueSegmentUpload(
        scheduleId,
        captured.segmentIndex,
        captured.blob,
        true
      );
      await uploadQueueRef.current;

      if (uploadSuccess) {
        setRecorderState("idle");
        return true;
      }

      setRecorderState("error");
      setErrorMessage("Lưu đoạn ghi hình lên máy chủ thất bại (đã giữ bản sao cục bộ).");
      toast.error("Tải đoạn ghi hình lên máy chủ thất bại");
      return false;
    })();

    inFlightStopPromiseRef.current = task;
    try {
      return await task;
    } finally {
      if (inFlightStopPromiseRef.current === task) {
        inFlightStopPromiseRef.current = null;
      }
    }
  }, [captureCurrentSegment, enqueueSegmentUpload, onRecordingStateChange, scheduleId]);

  const finalizeAndMerge = useCallback(
    async (options?: { waitForProcessing?: boolean }): Promise<InterviewRecordingResult | null> => {
      if (!scheduleId) return null;
      const waitForProcessing = options?.waitForProcessing ?? true;

      if (inFlightRotatePromiseRef.current) {
        await inFlightRotatePromiseRef.current;
      }
      if (inFlightStopPromiseRef.current) {
        await inFlightStopPromiseRef.current;
      }
      if (mediaRecorderRef.current && mediaRecorderRef.current.state !== "inactive") {
        await stopCurrentSegment();
      }
      await uploadQueueRef.current;

      let serverCount = 0;
      try {
        const statusRes = await interviewsApi.getRecordingStatus(scheduleId);
        serverCount = statusRes.data?.uploadedSegmentsCount ?? 0;
      } catch {
        serverCount = nextSegmentIndexRef.current;
      }

      // Re-upload any locally cached segments that failed or did not reach the server
      const localSegments = await listRecordingSegments(scheduleId);
      const persistedFailed = getFailedSegmentIndices(scheduleId);
      for (const seg of localSegments) {
        const needsUpload =
          (seg.segmentIndex >= serverCount ||
            failedSegmentIndicesRef.current.has(seg.segmentIndex) ||
            persistedFailed.has(seg.segmentIndex)) &&
          seg.blob.size > 0;
        if (needsUpload) {
          try {
            await interviewsApi.uploadRecordingSegment(scheduleId, seg.segmentIndex, seg.blob);
            recordSegmentUploadSuccess(scheduleId, seg.segmentIndex);
            serverCount = Math.max(serverCount, seg.segmentIndex + 1);
          } catch (err) {
            recordSegmentUploadFailure(scheduleId, seg.segmentIndex);
            const msg =
              (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
              "Không thể tải đoạn ghi hình lên máy chủ trước khi tổng hợp";
            setErrorMessage(msg);
            setRecorderState("error");
            if (shouldToastInCatch(err)) {
              toast.error(msg);
            }
            return null;
          }
        }
      }

      nextSegmentIndexRef.current = serverCount;
      setSegmentCount(serverCount);

      if (serverCount === 0) {
        setRecorderState("idle");
        return null;
      }

      setRecorderState("finalizing");
      setErrorMessage(null);

      try {
        const res = await interviewsApi.finalizeRecording(scheduleId, elapsedRef.current);
        let finalData = res.data;

        if (finalData.recordingStatus === "PROCESSING" && waitForProcessing) {
          for (let attempt = 0; attempt < 150; attempt += 1) {
            await new Promise((resolve) => window.setTimeout(resolve, 2000));
            const statusRes = await interviewsApi.getRecordingStatus(scheduleId);
            finalData = statusRes.data;
            if (finalData.recordingStatus === "READY" || finalData.recordingStatus === "FAILED") {
              break;
            }
          }
        }

        if (finalData.recordingStatus === "PROCESSING") {
          setFinalResult(finalData);
          setRecorderState("processing");
          localStorage.removeItem(`rikkei_meet_rec_active_${scheduleId}`);
          localStorage.removeItem(`rikkei_meet_rec_elapsed_${scheduleId}`);
          await clearLiveChunks(scheduleId);
          toast.info("Đang xử lý ghép video ở máy chủ...");
          return finalData;
        }

        if (finalData.recordingStatus === "FAILED") {
          throw new Error("Quá trình ghép video trên máy chủ thất bại");
        }

        if (finalData.recordingStatus !== "READY") {
          throw new Error("Trạng thái bản ghi trên máy chủ chưa sẵn sàng");
        }

        setFinalResult(finalData);
        setRecorderState("ready");
        localStorage.removeItem(`rikkei_meet_rec_active_${scheduleId}`);
        localStorage.removeItem(`rikkei_meet_rec_elapsed_${scheduleId}`);
        await clearLiveChunks(scheduleId);
        await clearRecordingSegments(scheduleId);
        clearAllFailedSegments(scheduleId);
        failedSegmentIndicesRef.current.clear();
        toast.success("Đã tổng hợp video buổi phỏng vấn thành công");
        return finalData;
      } catch (err) {
        const msg =
          (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
          (err instanceof Error ? err.message : null) ||
          "Không thể tổng hợp video trên máy chủ";
        setErrorMessage(msg);
        setRecorderState("error");
        if (shouldToastInCatch(err)) {
          toast.error(msg);
        }
        return null;
      }
    },
    [recordSegmentUploadFailure, recordSegmentUploadSuccess, scheduleId, stopCurrentSegment]
  );

  // Background polling after closing room when server is still merging video
  useEffect(() => {
    if (!scheduleId || finalResult?.recordingStatus !== "PROCESSING") return;
    let cancelled = false;

    (async () => {
      for (let attempt = 0; attempt < 480; attempt += 1) {
        await new Promise((resolve) => window.setTimeout(resolve, 2500));
        if (cancelled) return;
        try {
          const statusRes = await interviewsApi.getRecordingStatus(scheduleId);
          if (cancelled) return;
          const next = statusRes.data;
          if (next.recordingStatus === "READY") {
            setFinalResult(next);
            setRecorderState("ready");
            await clearRecordingSegments(scheduleId);
            clearAllFailedSegments(scheduleId);
            failedSegmentIndicesRef.current.clear();
            toast.success("Đã tổng hợp video buổi phỏng vấn thành công");
            return;
          }
          if (next.recordingStatus === "FAILED") {
            setFinalResult(next);
            setRecorderState("error");
            setErrorMessage("Quá trình ghép video trên máy chủ thất bại");
            toast.error("Quá trình ghép video trên máy chủ thất bại");
            return;
          }
        } catch {
          // Keep polling on transient network errors
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [scheduleId, finalResult?.recordingStatus]);

  const downloadRecording = useCallback(async () => {
    if (!scheduleId) return;
    try {
      const { blob, filename } = await interviewsApi.fetchRecordingBlob(scheduleId, true);
      const saved = await saveBlobWithFilePicker(blob, filename);
      if (saved) {
        toast.success("Đã tải video buổi phỏng vấn về máy");
      }
    } catch (_catchErr) {
      const localSegments = await listRecordingSegments(scheduleId);
      if (localSegments.length > 0) {
        const fallbackBlob = new Blob(
          localSegments.map((s) => s.blob),
          { type: "video/webm" }
        );
        const saved = await saveBlobWithFilePicker(fallbackBlob, `rikkei-meet-${scheduleId}.webm`);
        if (saved) {
          toast.info("Đã tải video từ bộ nhớ tạm cục bộ");
        }
      } else {
        if (shouldToastInCatch(_catchErr)) {
          toast.error("Không tìm thấy tệp video để tải xuống");
        }
      }
    }
  }, [scheduleId]);

  // Auto-rotate segment every 2 minutes without waiting on network upload (live 2s chunks still saved locally)
  useEffect(() => {
    if (!enabled || !scheduleId || recorderState !== "recording") return;
    const rotateTimer = window.setInterval(() => {
      void rotateCurrentSegment();
    }, 120_000);
    return () => window.clearInterval(rotateTimer);
  }, [enabled, recorderState, rotateCurrentSegment, scheduleId]);

  useEffect(() => {
    if (!scheduleId || recorderState !== "recording") return;
    const handleBeforeUnload = () => {
      localStorage.setItem(
        `rikkei_meet_rec_elapsed_${scheduleId}`,
        String(elapsedRef.current)
      );
      if (mediaRecorderRef.current && mediaRecorderRef.current.state === "recording") {
        try {
          mediaRecorderRef.current.requestData();
        } catch {
          // Ignore requestData error during unload
        }
      }
    };
    window.addEventListener("pagehide", handleBeforeUnload);
    window.addEventListener("beforeunload", handleBeforeUnload);
    return () => {
      window.removeEventListener("pagehide", handleBeforeUnload);
      window.removeEventListener("beforeunload", handleBeforeUnload);
    };
  }, [recorderState, scheduleId]);

  useEffect(() => {
    if (!enabled || !scheduleId) return;
    if (recoveredScheduleRef.current === scheduleId) return;
    recoveredScheduleRef.current = scheduleId;

    let cancelled = false;
    (async () => {
      let serverCount = 0;
      try {
        const statusRes = await interviewsApi.getRecordingStatus(scheduleId);
        serverCount = statusRes.data?.uploadedSegmentsCount ?? 0;
      } catch {
        serverCount = 0;
      }
      if (cancelled) return;

      const existingSegments = await listRecordingSegments(scheduleId);
      if (cancelled) return;
      let nextSegmentIdx = existingSegments.reduce(
        (maxIdx, seg) => Math.max(maxIdx, seg.segmentIndex + 1),
        serverCount
      );

      const liveChunks = await listLiveChunks(scheduleId);
      if (cancelled) return;

      if (liveChunks.length > 0) {
        const recoveredBlob = new Blob(liveChunks, { type: "video/webm" });
        if (recoveredBlob.size > 0) {
          const targetIdx = nextSegmentIdx;
          await saveRecordingSegment(scheduleId, targetIdx, recoveredBlob);
          await clearLiveChunks(scheduleId);
          nextSegmentIdx = targetIdx + 1;
          try {
            await interviewsApi.uploadRecordingSegment(
              scheduleId,
              targetIdx,
              recoveredBlob
            );
            recordSegmentUploadSuccess(scheduleId, targetIdx);
            serverCount = Math.max(serverCount, targetIdx + 1);
            toast.success(
              `Đã khôi phục đoạn ghi hình #${targetIdx + 1} trước khi tải lại trang`
            );
          } catch {
            recordSegmentUploadFailure(scheduleId, targetIdx);
            toast.warning(
              `Đã lưu tạm đoạn ghi hình #${targetIdx + 1} cục bộ và sẽ tự tải lên lại khi tổng hợp`
            );
          }
        } else {
          await clearLiveChunks(scheduleId);
        }
      }

      if (cancelled) return;
      nextSegmentIndexRef.current = nextSegmentIdx;
      setSegmentCount(Math.max(serverCount, nextSegmentIdx));

      const rawRecActive = localStorage.getItem(`rikkei_meet_rec_active_${scheduleId}`);
      const recStartedAt = rawRecActive ? Number(rawRecActive) : 0;
      const wasRecording =
        recStartedAt > 0 && Date.now() - recStartedAt < 2 * 60 * 60 * 1000;
      if (wasRecording) {
        const savedElapsed = Number(
          localStorage.getItem(`rikkei_meet_rec_elapsed_${scheduleId}`) ?? "0"
        );
        if (!Number.isNaN(savedElapsed) && savedElapsed > 0) {
          accumulatedElapsedMsRef.current = savedElapsed * 1000;
          elapsedRef.current = savedElapsed;
          setElapsedSeconds(savedElapsed);
        }
        await startRecording();
      } else if (rawRecActive) {
        localStorage.removeItem(`rikkei_meet_rec_active_${scheduleId}`);
        localStorage.removeItem(`rikkei_meet_rec_elapsed_${scheduleId}`);
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [enabled, recordSegmentUploadFailure, recordSegmentUploadSuccess, scheduleId, startRecording]);

  useEffect(() => {
    return () => {
      if (mediaRecorderRef.current && mediaRecorderRef.current.state !== "inactive") {
        try {
          mediaRecorderRef.current.stop();
        } catch {
          // Ignore stop errors on unmount
        }
      }
      cleanupMixer();
    };
  }, [cleanupMixer]);

  return {
    recorderState,
    segmentCount,
    elapsedSeconds,
    finalResult,
    errorMessage,
    startRecording,
    pauseRecording,
    resumeRecording,
    stopCurrentSegment,
    finalizeAndMerge,
    downloadRecording,
  };
}
