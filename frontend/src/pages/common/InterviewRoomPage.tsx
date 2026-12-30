import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Circle,
  ClipboardCheck,
  Clock,
  Download,
  Edit3,
  ExternalLink,
  FileText,
  Loader2,
  Lock,
  MessageSquare,
  Mic,
  MicOff,
  MonitorOff,
  MonitorUp,
  Pause,
  PhoneOff,
  Play,
  Send,
  ShieldCheck,
  Square,
  UserCheck,
  Users,
  UserX,
  Video,
  VideoOff,
  X,
} from "lucide-react";
import { toast } from "sonner";
import { interviewsApi } from "@/api/endpoints/interviews.api";
import { recruitmentApi, type InterviewRoundResult } from "@/api/endpoints/recruitment.api";
import { getRoundScoreMeta } from "@/features/hr-interviews/roundScoreUtils";
import { closeMeetRoomOrNavigate } from "@/features/interview-room/meetLinkUtils";
import { VideoTile } from "@/features/interview-room/VideoTile";
import { useInterviewRecorder } from "@/features/interview-room/useInterviewRecorder";
import { useInterviewWebRtcRoom } from "@/features/interview-room/useInterviewWebRtcRoom";
import { shouldToastInCatch } from "@/utils/jobSafety";

type SidebarTab = "participants" | "chat" | "evaluation";

function formatDuration(seconds: number): string {
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export function InterviewRoomPage() {
  const { scheduleId } = useParams<{ scheduleId: string }>();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [sidebarOpen, setSidebarOpen] = useState(true);
  const [sidebarTab, setSidebarTab] = useState<SidebarTab>("participants");
  const [pinnedPeerId, setPinnedPeerId] = useState<string | null>(null);
  const [floatingCamsCollapsed, setFloatingCamsCollapsed] = useState(false);
  const [chatInput, setChatInput] = useState("");
  const [readChatCount, setReadChatCount] = useState(0);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [endingInterview, setEndingInterview] = useState(false);
  const [evalResult, setEvalResult] = useState<InterviewRoundResult>("PENDING");
  const [evalScore, setEvalScore] = useState<string>("");
  const [evalNote, setEvalNote] = useState("");
  const [evalEditReason, setEvalEditReason] = useState("");
  const [isEditingScore, setIsEditingScore] = useState(false);
  const [savingEval, setSavingEval] = useState(false);
  const [evalSaved, setEvalSaved] = useState(false);

  const {
    data: accessRes,
    isLoading,
    error,
  } = useQuery({
    queryKey: ["interview-room-access", scheduleId],
    queryFn: () => interviewsApi.getRoomAccess(scheduleId!),
    enabled: Boolean(scheduleId),
    retry: false,
    staleTime: 0,
    gcTime: 0,
    refetchOnMount: "always",
    refetchOnWindowFocus: false,
  });

  const access = accessRes?.data ?? null;
  const isHost = access?.roleInRoom === "HOST";
  const backPath = isHost ? "/hr/interviews" : "/candidate/interviews";

  const { data: recruitmentRes } = useQuery({
    queryKey: ["interview-room-recruitment", access?.recruitmentId],
    queryFn: () => recruitmentApi.getReviewDetails(access!.recruitmentId),
    enabled: Boolean(isHost && access?.recruitmentId),
  });

  const recruitmentDetail = recruitmentRes?.data ?? null;
  const isJobClosed =
    recruitmentDetail?.jobStatus === "CLOSED" || recruitmentDetail?.jobStatus === "EXPIRED";

  const currentRound = useMemo(
    () => recruitmentDetail?.rounds?.find((r) => r.id === access?.roundId) ?? null,
    [recruitmentDetail, access]
  );

  const scoreMeta = getRoundScoreMeta({
    result: currentRound?.result ?? (evalSaved ? evalResult : "PENDING"),
    score: currentRound?.score ?? (evalSaved && evalScore.trim() !== "" ? Number(evalScore) : null),
    scoreEditCount: currentRound?.scoreEditCount,
    maxScoreEdits: currentRound?.maxScoreEdits,
    scoreLocked: currentRound?.scoreLocked,
    recruitmentStatus: recruitmentDetail?.recruitment?.status,
    jobStatus: recruitmentDetail?.jobStatus,
  });

  const evalSyncedRef = useRef<string | null>(null);

  useEffect(() => {
    if (!currentRound || !access) return;
    if (evalSyncedRef.current === access.roundId) return;
    evalSyncedRef.current = access.roundId;
    setEvalResult(currentRound.result);
    setEvalScore(currentRound.score !== null && currentRound.score !== undefined ? String(currentRound.score) : "");
    setEvalNote(currentRound.note ?? "");
    setEvalSaved(currentRound.result !== "PENDING" || currentRound.score !== null);
  }, [currentRound, access]);

  const room = useInterviewWebRtcRoom(access);
  const recorder = useInterviewRecorder({
    scheduleId,
    enabled: Boolean(isHost && room.roomPhase === "in_room" && !isJobClosed),
    selfDisplayName: access?.displayName ?? "Host",
    selfIsHost: isHost,
    localStream: room.localStream,
    screenStream: room.screenStream,
    micOn: room.micOn,
    camOn: room.camOn,
    screenSharing: room.screenSharing,
    remotePeers: room.remotePeers,
    chatMessages: room.chatMessages,
    selfPeerId: room.selfPeerId,
    onRecordingStateChange: room.sendRecordingState,
  });

  const autoJoinedRef = useRef<string | null>(null);

  useEffect(() => {
    if (!access) return;
    const rawJoinedAt = localStorage.getItem(`rikkei_meet_joined_${access.scheduleId}`);
    const joinedAt = rawJoinedAt ? Number(rawJoinedAt) : 0;
    const isFreshJoin = joinedAt > 0 && Date.now() - joinedAt < 2 * 60 * 60 * 1000;
    const shouldAutoRejoin = isFreshJoin && autoJoinedRef.current !== access.scheduleId;
    void room.initPreviewDevices().then(() => {
      if (shouldAutoRejoin) {
        autoJoinedRef.current = access.scheduleId;
        room.joinRoom();
      }
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [access?.scheduleId]);

  useEffect(() => {
    if (!scheduleId) return;
    if (room.roomPhase === "in_room") {
      localStorage.setItem(`rikkei_meet_joined_${scheduleId}`, String(Date.now()));
    } else if (room.roomPhase === "rejected" || room.roomPhase === "ended") {
      localStorage.removeItem(`rikkei_meet_joined_${scheduleId}`);
    }
  }, [room.roomPhase, scheduleId]);

  useEffect(() => {
    if (room.roomPhase !== "in_room") return;
    const startedAt = Date.now();
    const timer = window.setInterval(() => {
      setElapsedSeconds(Math.floor((Date.now() - startedAt) / 1000));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [room.roomPhase]);

  const prevRecordingActiveRef = useRef(false);

  useEffect(() => {
    const active = !isHost && room.roomPhase === "in_room" && room.roomRecordingActive;
    if (active && !prevRecordingActiveRef.current) {
      toast.info("Buổi phỏng vấn đang được nhà tuyển dụng ghi hình", { duration: 5000 });
    }
    prevRecordingActiveRef.current = active;
  }, [isHost, room.roomPhase, room.roomRecordingActive]);

  const isChatVisible = sidebarOpen && sidebarTab === "chat";
  const unreadChatCount = isChatVisible ? 0 : Math.max(0, room.chatMessages.length - readChatCount);

  useEffect(() => {
    if (isChatVisible && readChatCount !== room.chatMessages.length) {
      setReadChatCount(room.chatMessages.length);
    }
  }, [isChatVisible, readChatCount, room.chatMessages.length]);

  const handleOpenChatTab = () => {
    setSidebarOpen(true);
    setSidebarTab("chat");
    setReadChatCount(room.chatMessages.length);
  };

  const handleOpenParticipantsTab = () => {
    setSidebarOpen((prev) => (sidebarTab === "participants" ? !prev : true));
    setSidebarTab("participants");
  };

  const handleSendChat = (e: React.FormEvent) => {
    e.preventDefault();
    if (!chatInput.trim()) return;
    room.sendChatMessage(chatInput);
    setChatInput("");
  };

  const handleStopAndFinalizeRecording = async () => {
    const result = await recorder.finalizeAndMerge();
    if (result?.recordingStatus === "READY") {
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
      void queryClient.invalidateQueries({ queryKey: ["interview-room-access", scheduleId] });
    }
  };

  const hasPendingRecordingToFinalize = () =>
    recorder.recorderState !== "ready" &&
    recorder.recorderState !== "processing" &&
    (recorder.recorderState === "recording" ||
      recorder.recorderState === "paused" ||
      recorder.recorderState === "uploading" ||
      recorder.recorderState === "error" ||
      recorder.segmentCount > 0);

  const handleLeave = async () => {
    if (isHost && hasPendingRecordingToFinalize()) {
      await recorder.finalizeAndMerge({ waitForProcessing: false });
    }
    if (scheduleId) {
      localStorage.removeItem(`rikkei_meet_joined_${scheduleId}`);
    }
    room.leaveRoom();
    closeMeetRoomOrNavigate(backPath, navigate);
  };

  const handleEndInterviewForAll = async () => {
    if (!scheduleId || !isHost) return;
    if (isJobClosed) {
      toast.error("Tin tuyển dụng đã đóng hoặc hết hạn, không thể thao tác kết thúc buổi phỏng vấn");
      return;
    }
    setEndingInterview(true);
    try {
      if (hasPendingRecordingToFinalize()) {
        await recorder.finalizeAndMerge({ waitForProcessing: false });
      }
      localStorage.removeItem(`rikkei_meet_joined_${scheduleId}`);
      await interviewsApi.completeInterview(scheduleId);
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
      room.endRoomForAll();
      toast.success("Đã kết thúc buổi phỏng vấn");
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể cập nhật trạng thái kết thúc buổi phỏng vấn");
      }
    } finally {
      setEndingInterview(false);
    }
  };

  const handleSaveEvaluation = async (
    e: React.FormEvent,
    options?: { closeAfterSave?: boolean }
  ) => {
    e.preventDefault();
    if (!access || !isHost) return;
    if (isJobClosed) {
      toast.error("Tin tuyển dụng đã đóng hoặc hết hạn, không thể chấm hoặc sửa điểm");
      return;
    }
    if (scoreMeta.isLocked) {
      toast.error("Vòng phỏng vấn này đã khóa sửa điểm");
      return;
    }
    if (scoreMeta.isScored && !evalEditReason.trim()) {
      toast.error("Vui lòng nhập lý do khi sửa điểm phỏng vấn");
      return;
    }
    const parsedScore = evalScore.trim() === "" ? null : Number(evalScore);
    if (parsedScore !== null && (Number.isNaN(parsedScore) || parsedScore < 0 || parsedScore > 100)) {
      toast.error("Điểm đánh giá phải từ 0 đến 100");
      return;
    }
    setSavingEval(true);
    try {
      await recruitmentApi.updateRound(access.recruitmentId, access.roundId, {
        result: evalResult,
        score: parsedScore,
        note: evalNote.trim() || undefined,
        editReason: scoreMeta.isScored ? evalEditReason.trim() : undefined,
      });
      setEvalSaved(evalResult !== "PENDING" || parsedScore !== null);
      setEvalEditReason("");
      setIsEditingScore(false);
      void queryClient.invalidateQueries({ queryKey: ["recruitment", access.recruitmentId] });
      void queryClient.invalidateQueries({ queryKey: ["interview-room-recruitment", access.recruitmentId] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      toast.success(
        scoreMeta.isScored
          ? "Đã cập nhật điểm phỏng vấn kèm lý do chỉnh sửa"
          : "Đã lưu kết quả chấm điểm vòng phỏng vấn"
      );
      if (options?.closeAfterSave) {
        closeMeetRoomOrNavigate(backPath, navigate);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        "Không thể lưu đánh giá vòng phỏng vấn";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    } finally {
      setSavingEval(false);
    }
  };

  const [activeSpeakerId, setActiveSpeakerId] = useState<string | null>(null);
  const lastSpeakerSwitchRef = useRef<number>(0);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const remotePeersRef = useRef(room.remotePeers);
  remotePeersRef.current = room.remotePeers;

  const audioPeersSignature = useMemo(
    () =>
      room.remotePeers
        .filter((p) => p.info.micOn && p.stream && p.stream.getAudioTracks().some((t) => t.enabled && t.readyState === "live"))
        .map((p) => `${p.info.peerId}:${p.stream?.id ?? ""}`)
        .sort()
        .join("|"),
    [room.remotePeers]
  );

  useEffect(() => {
    return () => {
      void audioCtxRef.current?.close().catch(() => {});
      audioCtxRef.current = null;
    };
  }, []);

  useEffect(() => {
    if (!audioPeersSignature) {
      return;
    }
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return;

    const audioPeers = remotePeersRef.current.filter(
      (p) => p.info.micOn && p.stream && p.stream.getAudioTracks().some((t) => t.enabled && t.readyState === "live")
    );
    if (audioPeers.length === 0) return;

    if (!audioCtxRef.current || audioCtxRef.current.state === "closed") {
      try {
        audioCtxRef.current = new AudioCtx();
      } catch {
        return;
      }
    }
    const ctx = audioCtxRef.current;

    const analysers: Array<{ peerId: string; analyser: AnalyserNode; data: Uint8Array<ArrayBuffer> }> = [];
    const sources: MediaStreamAudioSourceNode[] = [];
    for (const peer of audioPeers) {
      try {
        const src = ctx.createMediaStreamSource(peer.stream!);
        const analyser = ctx.createAnalyser();
        analyser.fftSize = 256;
        src.connect(analyser);
        sources.push(src);
        analysers.push({
          peerId: peer.info.peerId,
          analyser,
          data: new Uint8Array(new ArrayBuffer(analyser.frequencyBinCount)),
        });
      } catch {
        // Ignore stream without playable audio track
      }
    }

    if (analysers.length === 0) {
      return;
    }

    const interval = window.setInterval(() => {
      let loudestId: string | null = null;
      let maxRms = 14;
      for (const item of analysers) {
        item.analyser.getByteFrequencyData(item.data);
        let sum = 0;
        for (let i = 0; i < item.data.length; i++) {
          sum += item.data[i];
        }
        const avg = sum / item.data.length;
        if (avg > maxRms) {
          maxRms = avg;
          loudestId = item.peerId;
        }
      }
      const now = Date.now();
      if (loudestId && now - lastSpeakerSwitchRef.current >= 800) {
        lastSpeakerSwitchRef.current = now;
        setActiveSpeakerId((prev) => (prev === loudestId ? prev : loudestId));
      }
    }, 250);

    return () => {
      window.clearInterval(interval);
      for (const src of sources) {
        try {
          src.disconnect();
        } catch {
          // ignore
        }
      }
    };
  }, [audioPeersSignature]);

  const effectiveActiveSpeakerId = useMemo(() => {
    if (!activeSpeakerId) return null;
    const stillSpeakingEligible = room.remotePeers.some(
      (p) => p.info.peerId === activeSpeakerId && p.info.micOn
    );
    return stillSpeakingEligible ? activeSpeakerId : null;
  }, [activeSpeakerId, room.remotePeers]);

  useEffect(() => {
    if (room.roomPhase !== "ended") return;
    void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
    void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
    if (access?.recruitmentId) {
      void queryClient.invalidateQueries({ queryKey: ["recruitment", access.recruitmentId] });
    }
    if (access && !isHost) {
      const timer = window.setTimeout(() => {
        closeMeetRoomOrNavigate(backPath, navigate);
      }, 1000);
      return () => window.clearTimeout(timer);
    }
  }, [access, backPath, isHost, navigate, queryClient, room.roomPhase]);

  const sharingRemotePeerId =
    room.remotePeers.find((p) => p.info.screenSharing)?.info.peerId ?? null;

  // Khi có người bắt đầu chia sẻ màn hình, tự bỏ ghim cam cũ để đưa màn hình chia sẻ lên khung chính (kiểu Google Meet)
  useEffect(() => {
    if (room.screenSharing || sharingRemotePeerId) {
      setPinnedPeerId(null);
    }
  }, [room.screenSharing, sharingRemotePeerId]);

  const spotlightPeer = useMemo(() => {
    if (pinnedPeerId === "self-screen" && room.screenSharing && room.screenStream) {
      return { type: "self-screen" as const };
    }
    if (pinnedPeerId === "self") return { type: "self" as const };
    if (pinnedPeerId) {
      const found = room.remotePeers.find((p) => p.info.peerId === pinnedPeerId);
      if (found) {
        if (found.info.screenSharing) {
          return { type: "remote-screen" as const, peer: found };
        }
        return { type: "remote" as const, peer: found };
      }
    }
    if (room.screenSharing && room.screenStream) {
      return { type: "self-screen" as const };
    }
    const sharingRemote = room.remotePeers.find((p) => p.info.screenSharing);
    if (sharingRemote) return { type: "remote-screen" as const, peer: sharingRemote };
    if (effectiveActiveSpeakerId) {
      const speakingRemote = room.remotePeers.find((p) => p.info.peerId === effectiveActiveSpeakerId);
      if (speakingRemote) return { type: "remote" as const, peer: speakingRemote };
    }
    if (room.remotePeers.length > 0) {
      return { type: "remote" as const, peer: room.remotePeers[0] };
    }
    return null;
  }, [effectiveActiveSpeakerId, pinnedPeerId, room.remotePeers, room.screenSharing, room.screenStream]);

  const isScreenShareStage =
    spotlightPeer?.type === "self-screen" || spotlightPeer?.type === "remote-screen";
  const hasAnyActiveScreenShare = room.screenSharing || Boolean(sharingRemotePeerId);

  if (isLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#0f1014] text-white">
        <div className="flex flex-col items-center gap-3">
          <Loader2 className="h-8 w-8 animate-spin text-[#f05123]" />
          <p className="text-sm text-white/70">Đang xác thực quyền vào phòng phỏng vấn...</p>
        </div>
      </div>
    );
  }

  if (error || !access) {
    const errData = (error as { response?: { data?: { code?: string; message?: string } } })?.response?.data;
    const isCompleted = errData?.code === "INTERVIEW_COMPLETED";
    const errMsg =
      errData?.message ||
      "Bạn không có quyền truy cập phòng phỏng vấn này hoặc lịch phỏng vấn không tồn tại.";
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#0f1014] p-6 text-white">
        <div className="w-full max-w-md rounded-2xl border border-white/10 bg-[#18191e] p-6 text-center">
          <div
            className={`mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full ${
              isCompleted ? "bg-emerald-500/15 text-emerald-400" : "bg-red-500/15 text-red-400"
            }`}
          >
            {isCompleted ? <CheckCircle2 className="h-6 w-6" /> : <ShieldCheck className="h-6 w-6" />}
          </div>
          <h1 className="text-lg font-semibold">
            {isCompleted ? "Buổi phỏng vấn đã kết thúc" : "Không thể vào phòng phỏng vấn"}
          </h1>
          <p className="mt-2 text-sm text-white/65">{errMsg}</p>
          <button
            type="button"
            onClick={() => closeMeetRoomOrNavigate("/", navigate)}
            className="mt-6 inline-flex items-center gap-2 rounded-xl bg-[#f05123] px-4 py-2.5 text-sm font-medium text-white transition hover:bg-[#d9451b]"
          >
            <ArrowLeft className="h-4 w-4" />
            Quay về trang chủ
          </button>
        </div>
      </div>
    );
  }

  // Pre-join Lobby or Waiting Room
  if (room.roomPhase === "lobby" || room.roomPhase === "connecting" || room.roomPhase === "waiting") {
    const isWaiting = room.roomPhase === "waiting";
    return (
      <div className="flex min-h-screen flex-col bg-[#0f1014] text-white">
        <header className="flex items-center justify-between border-b border-white/10 px-6 py-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={handleLeave}
              className="rounded-lg border border-white/10 p-2 text-white/70 transition hover:bg-white/5 hover:text-white"
            >
              <ArrowLeft className="h-4 w-4" />
            </button>
            <div>
              <h1 className="text-base font-semibold">
                Rikkei Meet • Vòng {access.roundNo}: {access.roundName}
              </h1>
              <p className="text-xs text-white/60">
                {new Date(access.startAt).toLocaleString("vi-VN")} –{" "}
                {new Date(access.endAt).toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" })}
              </p>
            </div>
          </div>
          <span className="rounded-full border border-white/10 bg-white/5 px-3 py-1 text-xs font-medium text-white/80">
            {isHost ? "Vai trò: Nhà tuyển dụng (Host)" : "Vai trò: Ứng viên"}
          </span>
        </header>

        <main className="mx-auto flex w-full max-w-5xl flex-1 flex-col items-center justify-center gap-8 p-6 lg:flex-row">
          <div className="w-full max-w-xl">
            <VideoTile
              stream={room.localStream}
              displayName={access.displayName}
              roleLabel={isHost ? "Host" : "Bạn"}
              micOn={room.micOn}
              camOn={room.camOn}
              muted
              mirrored
              className="aspect-video w-full shadow-2xl"
            />

            <div className="mt-4 flex items-center justify-center gap-3">
              <button
                type="button"
                onClick={room.toggleMic}
                className={`inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-sm font-medium transition ${
                  room.micOn
                    ? "border border-white/15 bg-white/10 text-white hover:bg-white/15"
                    : "bg-red-500 text-white hover:bg-red-600"
                }`}
              >
                {room.micOn ? <Mic className="h-4 w-4" /> : <MicOff className="h-4 w-4" />}
                {room.micOn ? "Đang bật Mic" : "Đang tắt Mic"}
              </button>

              <button
                type="button"
                onClick={room.toggleCam}
                className={`inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-sm font-medium transition ${
                  room.camOn
                    ? "border border-white/15 bg-white/10 text-white hover:bg-white/15"
                    : "bg-red-500 text-white hover:bg-red-600"
                }`}
              >
                {room.camOn ? <Video className="h-4 w-4" /> : <VideoOff className="h-4 w-4" />}
                {room.camOn ? "Đang bật Camera" : "Đang tắt Camera"}
              </button>
            </div>

            {room.deviceWarning && (
              <p className="mt-3 text-center text-xs text-amber-300/90">{room.deviceWarning}</p>
            )}
          </div>

          <div className="w-full max-w-sm rounded-2xl border border-white/10 bg-[#18191e] p-6">
            {isWaiting ? (
              <div className="space-y-4 text-center">
                <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-amber-500/15 text-amber-400">
                  <Clock className="h-6 w-6 animate-pulse" />
                </div>
                <h2 className="text-lg font-semibold">Đang ở phòng chờ</h2>
                <p className="text-sm text-white/70">
                  {room.statusReason ||
                    "Vui lòng đợi nhà tuyển dụng duyệt bạn vào phòng phỏng vấn. Khi được duyệt, hệ thống sẽ tự động kết nối."}
                </p>
                <button
                  type="button"
                  onClick={handleLeave}
                  className="w-full rounded-xl border border-white/15 bg-white/5 px-4 py-2.5 text-sm font-medium text-white/80 transition hover:bg-white/10"
                >
                  Rời phòng chờ
                </button>
              </div>
            ) : (
              <div className="space-y-4">
                <h2 className="text-lg font-semibold">Sẵn sàng tham gia?</h2>
                <p className="text-sm text-white/65">
                  {isHost
                    ? "Bạn sẽ vào phòng ngay với quyền Host để duyệt ứng viên từ phòng chờ."
                    : "Khi bấm tham gia, bạn sẽ vào phòng chờ và đợi nhà tuyển dụng duyệt vào buổi phỏng vấn."}
                </p>
                <div className="rounded-xl border border-white/10 bg-black/25 p-3 text-xs text-white/70 space-y-1">
                  <div>
                    <span className="text-white/45">Ứng viên:</span>{" "}
                    {access.candidateEmail || "Ứng viên"}
                  </div>
                  <div>
                    <span className="text-white/45">Người phỏng vấn:</span>{" "}
                    {access.interviewerEmail || "Nhà tuyển dụng"}
                  </div>
                </div>
                <button
                  type="button"
                  disabled={room.roomPhase === "connecting"}
                  onClick={room.joinRoom}
                  className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#f05123] px-4 py-3 text-sm font-semibold text-white transition hover:bg-[#d9451b] disabled:opacity-60"
                >
                  {room.roomPhase === "connecting" && <Loader2 className="h-4 w-4 animate-spin" />}
                  {isHost ? "Vào phòng phỏng vấn (Host)" : "Tham gia phòng chờ"}
                </button>
              </div>
            )}
          </div>
        </main>
      </div>
    );
  }

  // Rejected or Ended screen
  if (room.roomPhase === "rejected" || room.roomPhase === "ended") {
    if (room.roomPhase === "ended" && isHost) {
      const attendees =
        room.participatedPeers.length > 0
          ? room.participatedPeers
          : [
              {
                peerId: "primary-candidate",
                userId: access.recruitmentId,
                roleInRoom: "PARTICIPANT",
                displayName: access.candidateEmail || "Ứng viên",
                micOn: false,
                camOn: false,
                screenSharing: false,
              },
            ];

      return (
        <div className="min-h-screen bg-[#0f1014] p-6 text-white">
          <div className="mx-auto max-w-4xl space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-white/10 bg-[#18191e] p-6">
              <div>
                <div className="inline-flex items-center gap-2 rounded-full bg-emerald-500/15 px-3 py-1 text-xs font-medium text-emerald-300">
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  Buổi phỏng vấn đã kết thúc
                </div>
                <h1 className="mt-2 text-xl font-semibold">
                  Chấm điểm ứng viên • Vòng {access.roundNo}: {access.roundName}
                </h1>
                <p className="mt-1 text-xs text-white/60">
                  Chấm điểm trực tiếp cho ứng viên tham gia; kết quả sẽ đồng bộ ngay về Chi tiết đơn ứng tuyển.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                {isHost && recorder.finalResult?.recordingStatus === "PROCESSING" && (
                  <span className="inline-flex items-center gap-1.5 rounded-xl border border-amber-500/35 bg-amber-500/15 px-4 py-2 text-xs font-medium text-amber-200">
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                    Đang tổng hợp video...
                  </span>
                )}
                {isHost && recorder.finalResult?.recordingStatus === "READY" && (
                  <button
                    type="button"
                    onClick={() => void recorder.downloadRecording()}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-emerald-500/40 bg-emerald-500/15 px-4 py-2 text-xs font-semibold text-emerald-300 hover:bg-emerald-500/25"
                  >
                    <Download className="h-4 w-4" />
                    Tải video về máy
                  </button>
                )}
                <a
                  href={`/hr/applications/${access.recruitmentId}`}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-white/15 bg-white/5 px-4 py-2 text-xs font-medium text-white hover:bg-white/10"
                >
                  <ClipboardCheck className="h-4 w-4 text-emerald-400" />
                  Xem chi tiết đơn
                </a>
                <button
                  type="button"
                  onClick={() => closeMeetRoomOrNavigate(backPath, navigate)}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-[#f05123] px-4 py-2 text-xs font-semibold text-white hover:bg-[#d9451b]"
                >
                  <ArrowLeft className="h-4 w-4" />
                  Về lịch phỏng vấn
                </button>
              </div>
            </div>

            <div className="overflow-hidden rounded-2xl border border-white/10 bg-[#18191e]">
              <div className="border-b border-white/10 px-6 py-4">
                <h2 className="text-sm font-semibold">
                  Danh sách ứng viên tham gia ({attendees.length})
                </h2>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-white/10 bg-white/[0.03] text-white/60">
                    <tr>
                      <th className="px-6 py-3 font-medium">Ứng viên</th>
                      <th className="px-4 py-3 font-medium">Vị trí / Đơn</th>
                      <th className="px-4 py-3 font-medium">Trạng thái chấm điểm</th>
                      <th className="px-6 py-3 text-right font-medium">Hồ sơ</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-white/10">
                    {attendees.map((att) => (
                      <tr key={att.peerId} className="hover:bg-white/[0.02]">
                        <td className="px-6 py-3.5 font-medium text-white">{att.displayName}</td>
                        <td className="px-4 py-3.5 text-white/70">
                          Vòng {access.roundNo} - {access.roundName}
                        </td>
                        <td className="px-4 py-3.5">
                          {evalSaved && evalResult !== "PENDING" ? (
                            <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/15 px-2.5 py-1 text-[11px] font-semibold text-emerald-300">
                              <CheckCircle2 className="h-3 w-3" />
                              Đã chấm điểm ({evalResult}
                              {evalScore ? ` • ${evalScore}/100` : ""})
                            </span>
                          ) : (
                            <span className="inline-flex items-center rounded-full bg-amber-500/15 px-2.5 py-1 text-[11px] font-medium text-amber-300">
                              Chờ chấm điểm
                            </span>
                          )}
                        </td>
                        <td className="px-6 py-3.5 text-right">
                          {recruitmentDetail?.cvSnapshotUrl ? (
                            <button
                              type="button"
                              onClick={() =>
                                void recruitmentApi
                                  .openCvSnapshot(access.recruitmentId)
                                  .catch((_catchErr) => { if (shouldToastInCatch(_catchErr)) toast.error("Không thể mở snapshot CV"); })
                              }
                              className="inline-flex items-center gap-1 rounded-lg bg-white/10 px-2.5 py-1 text-[11px] font-medium text-white hover:bg-white/20 cursor-pointer"
                            >
                              <FileText className="h-3 w-3 text-[#f05123]" />
                              Xem CV
                            </button>
                          ) : (
                            <span className="text-white/40">—</span>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <form
                onSubmit={(e) => void handleSaveEvaluation(e, { closeAfterSave: true })}
                className="border-t border-white/10 bg-black/20 p-6 space-y-4"
              >
                {isJobClosed && (
                  <div className="flex items-center gap-2 rounded-xl border border-amber-400/30 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-200">
                    <Lock className="h-4 w-4 shrink-0" />
                    <span>Tin tuyển dụng đã đóng/hết hạn — chỉ được xem thông tin, không thể chấm hoặc sửa điểm.</span>
                  </div>
                )}
                {scoreMeta.isScored && (
                  <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-white/10 bg-white/5 px-4 py-2.5 text-xs">
                    <span className="text-emerald-300 font-medium">
                      Vòng này đã chấm điểm (đã sửa {scoreMeta.editCount}/{scoreMeta.maxEdits} lần)
                    </span>
                    {scoreMeta.isLocked ? (
                      <span className="inline-flex items-center gap-1 rounded-full bg-rose-500/20 px-2.5 py-0.5 text-[11px] font-semibold text-rose-300">
                        <Lock className="h-3 w-3" /> Đã khóa sửa điểm
                      </span>
                    ) : !isEditingScore ? (
                      <button
                        type="button"
                        onClick={() => setIsEditingScore(true)}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-amber-400/40 bg-amber-500/15 px-3 py-1 text-xs font-semibold text-amber-200 hover:bg-amber-500/25"
                      >
                        <Edit3 className="h-3.5 w-3.5" />
                        Sửa điểm
                      </button>
                    ) : (
                      <button
                        type="button"
                        onClick={() => {
                          setIsEditingScore(false);
                          setEvalEditReason("");
                        }}
                        className="text-xs text-white/60 hover:text-white"
                      >
                        Hủy sửa
                      </button>
                    )}
                  </div>
                )}
                {!isJobClosed && (!scoreMeta.isScored || (isEditingScore && !scoreMeta.isLocked)) && (
                  <>
                    <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                      <div>
                        <label className="mb-1 block text-xs font-medium text-white/75">
                          Kết quả vòng phỏng vấn
                        </label>
                        <select
                          value={evalResult}
                          onChange={(e) => setEvalResult(e.target.value as InterviewRoundResult)}
                          className="w-full rounded-xl border border-white/10 bg-[#0f1014] px-3 py-2 text-xs text-white focus:border-[#f05123] focus:outline-none"
                        >
                          <option value="PASS">Đạt vòng phỏng vấn (PASS)</option>
                          <option value="FAIL">Không đạt (FAIL)</option>
                          <option value="PENDING">Đang chờ đánh giá (PENDING)</option>
                        </select>
                      </div>
                      <div>
                        <label className="mb-1 block text-xs font-medium text-white/75">
                          Điểm đánh giá (0 - 100)
                        </label>
                        <input
                          type="number"
                          min={0}
                          max={100}
                          value={evalScore}
                          onChange={(e) => setEvalScore(e.target.value)}
                          placeholder="VD: 88"
                          className="w-full rounded-xl border border-white/10 bg-[#0f1014] px-3 py-2 text-xs text-white placeholder:text-white/35 focus:border-[#f05123] focus:outline-none"
                        />
                      </div>
                    </div>
                    <div>
                      <label className="mb-1 block text-xs font-medium text-white/75">
                        Nhận xét phỏng vấn
                      </label>
                      <textarea
                        rows={3}
                        value={evalNote}
                        onChange={(e) => setEvalNote(e.target.value)}
                        placeholder="Ghi chú điểm mạnh, điểm cần cải thiện..."
                        className="w-full rounded-xl border border-white/10 bg-[#0f1014] px-3 py-2 text-xs text-white placeholder:text-white/35 focus:border-[#f05123] focus:outline-none"
                      />
                    </div>
                    {scoreMeta.isScored && (
                      <div>
                        <label className="mb-1 block text-xs font-medium text-amber-200">
                          Lý do sửa điểm <span className="text-rose-400">*</span>
                        </label>
                        <textarea
                          rows={2}
                          required
                          value={evalEditReason}
                          onChange={(e) => setEvalEditReason(e.target.value)}
                          placeholder="Nêu rõ lý do điều chỉnh điểm/kết quả (bắt buộc)..."
                          className="w-full rounded-xl border border-amber-400/40 bg-[#0f1014] px-3 py-2 text-xs text-white placeholder:text-white/35 focus:border-[#f05123] focus:outline-none"
                        />
                      </div>
                    )}
                    <div className="flex justify-end">
                      <button
                        type="submit"
                        disabled={savingEval}
                        className="inline-flex items-center gap-2 rounded-xl bg-[#f05123] px-5 py-2.5 text-xs font-semibold text-white transition hover:bg-[#d9451b] disabled:opacity-60"
                      >
                        {savingEval && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                        {scoreMeta.isScored ? "Xác nhận sửa điểm" : "Chấm điểm"}
                      </button>
                    </div>
                  </>
                )}
              </form>
            </div>
          </div>
        </div>
      );
    }

    return (
      <div className="flex min-h-screen items-center justify-center bg-[#0f1014] p-6 text-white">
        <div className="w-full max-w-md rounded-2xl border border-white/10 bg-[#18191e] p-6 text-center">
          <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-white/10 text-white">
            <PhoneOff className="h-6 w-6" />
          </div>
          <h1 className="text-lg font-semibold">
            {room.roomPhase === "rejected" ? "Yêu cầu vào phòng bị từ chối" : "Buổi phỏng vấn đã kết thúc"}
          </h1>
          <p className="mt-2 text-sm text-white/65">
            {room.statusReason || "Cảm ơn bạn đã tham gia phỏng vấn qua Rikkei Meet."}
          </p>
          <button
            type="button"
            onClick={() => closeMeetRoomOrNavigate(backPath, navigate)}
            className="mt-6 inline-flex items-center gap-2 rounded-xl bg-[#f05123] px-4 py-2.5 text-sm font-medium text-white transition hover:bg-[#d9451b]"
          >
            <ArrowLeft className="h-4 w-4" />
            Quay lại quản lý phỏng vấn
          </button>
        </div>
      </div>
    );
  }

  const totalParticipantsInRoom = 1 + room.remotePeers.length;

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-[#0f1014] text-white">
      {/* Top Bar */}
      <header className="flex shrink-0 items-center justify-between border-b border-white/10 bg-[#14151a] px-5 py-3">
        <div className="flex items-center gap-3">
          <span className="inline-flex h-2.5 w-2.5 rounded-full bg-emerald-400" />
          <div>
            <h1 className="text-sm font-semibold">
              Vòng {access.roundNo}: {access.roundName}
            </h1>
            <p className="text-[11px] text-white/55">Rikkei Meet • {totalParticipantsInRoom} người trong phòng</p>
          </div>
        </div>

        <div className="flex items-center gap-3">
          {(room.roomRecordingActive || recorder.recorderState === "recording") && (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-red-500/20 px-3 py-1 text-xs font-semibold text-red-300 ring-1 ring-red-400/40">
              <Circle className="h-2.5 w-2.5 fill-red-500 text-red-500 animate-pulse" />
              {recorder.recorderState === "recording"
                ? `REC ${formatDuration(recorder.elapsedSeconds)}`
                : "REC"}
            </span>
          )}
          {isHost && room.waitingPeers.length > 0 && (
            <button
              type="button"
              onClick={handleOpenParticipantsTab}
              className="inline-flex items-center gap-1.5 rounded-full bg-amber-500/20 px-3 py-1 text-xs font-medium text-amber-300 ring-1 ring-amber-400/30 transition hover:bg-amber-500/30"
            >
              <Users className="h-3.5 w-3.5" />
              {room.waitingPeers.length} ứng viên đang chờ duyệt
            </button>
          )}
          <div className="flex items-center gap-1.5 rounded-lg bg-white/5 px-3 py-1.5 text-xs font-mono text-white/80">
            <Clock className="h-3.5 w-3.5 text-[#f05123]" />
            {formatDuration(elapsedSeconds)}
          </div>
        </div>
      </header>

      {/* Main Content */}
      <div className="flex min-h-0 flex-1">
        {/* Video Stage */}
        <div className="relative flex min-w-0 flex-1 flex-col p-2 sm:p-3">
          {isScreenShareStage && spotlightPeer ? (
            <div className="relative flex min-h-0 flex-1 overflow-hidden rounded-2xl border border-white/10 bg-black">
              {spotlightPeer.type === "self-screen" ? (
                <VideoTile
                  stream={room.screenStream}
                  displayName={`${access.displayName} (Bạn)`}
                  roleLabel="Trình chiếu"
                  micOn={room.micOn}
                  camOn={true}
                  screenSharing={true}
                  muted
                  mirrored={false}
                  isPinned={pinnedPeerId === "self-screen"}
                  onTogglePin={() => setPinnedPeerId((p) => (p === "self-screen" ? null : "self-screen"))}
                  className="h-full w-full rounded-none border-0"
                />
              ) : (
                <VideoTile
                  stream={spotlightPeer.peer.screenStream ?? spotlightPeer.peer.stream}
                  displayName={spotlightPeer.peer.info.displayName}
                  roleLabel="Trình chiếu"
                  micOn={spotlightPeer.peer.info.micOn}
                  camOn={true}
                  screenSharing={true}
                  isSpeaking={effectiveActiveSpeakerId === spotlightPeer.peer.info.peerId}
                  isPinned={pinnedPeerId === spotlightPeer.peer.info.peerId}
                  onTogglePin={() =>
                    setPinnedPeerId((p) =>
                      p === spotlightPeer.peer.info.peerId ? null : spotlightPeer.peer.info.peerId
                    )
                  }
                  className="h-full w-full rounded-none border-0"
                />
              )}

              {/* Slim Top-Center Screen Share Status Pill */}
              <div className="pointer-events-none absolute top-3 left-1/2 z-20 -translate-x-1/2">
                <div className="pointer-events-auto inline-flex items-center gap-2.5 rounded-full border border-white/15 bg-[#14151a]/85 px-3.5 py-1.5 text-xs text-white shadow-lg backdrop-blur">
                  <MonitorUp className="h-3.5 w-3.5 text-emerald-400" />
                  <span className="font-medium">
                    {spotlightPeer.type === "self-screen"
                      ? "Bạn đang chia sẻ màn hình"
                      : `${spotlightPeer.peer.info.displayName} đang chia sẻ màn hình`}
                  </span>
                  {room.screenSharing && (
                    <button
                      type="button"
                      onClick={() => void room.toggleScreenShare()}
                      className="rounded-full bg-red-500/85 px-2.5 py-0.5 text-[11px] font-semibold text-white transition hover:bg-red-500"
                    >
                      Dừng chia sẻ
                    </button>
                  )}
                </div>
              </div>

              {/* Floating Top-Right Shunk Cameras (Both Presenter & Viewer) */}
              <div className="absolute top-3 right-3 z-20 flex flex-col items-end gap-2">
                <button
                  type="button"
                  onClick={() => setFloatingCamsCollapsed((v) => !v)}
                  className="inline-flex items-center gap-1 rounded-full border border-white/15 bg-[#14151a]/85 px-2.5 py-1 text-[11px] font-medium text-white/85 shadow backdrop-blur transition hover:bg-[#1e2028]"
                >
                  {floatingCamsCollapsed ? (
                    <>
                      <ChevronDown className="h-3 w-3" />
                      Hiện camera ({totalParticipantsInRoom})
                    </>
                  ) : (
                    <>
                      <ChevronUp className="h-3 w-3" />
                      Thu gọn cam
                    </>
                  )}
                </button>

                {!floatingCamsCollapsed && (
                  <div className="flex max-h-[calc(100vh-14rem)] flex-col gap-2 overflow-y-auto pr-0.5">
                    <VideoTile
                      stream={room.localStream}
                      displayName={`${access.displayName} (Bạn)`}
                      roleLabel={isHost ? "Host" : undefined}
                      micOn={room.micOn}
                      camOn={room.camOn}
                      screenSharing={false}
                      compact
                      muted
                      mirrored={true}
                      onTogglePin={() => setPinnedPeerId("self")}
                      className="aspect-video w-40 shrink-0 shadow-2xl ring-1 ring-white/20 sm:w-48"
                    />
                    {room.remotePeers.map((peer) => {
                      // When peer uses legacy single-stream fallback without distinct screenStream, avoid duplicating screen into cam box
                      const hasDistinctCam =
                        !peer.info.screenSharing || Boolean(peer.screenStream);
                      if (!hasDistinctCam) return null;
                      return (
                        <VideoTile
                          key={peer.info.peerId}
                          stream={peer.stream}
                          displayName={peer.info.displayName}
                          roleLabel={peer.info.roleInRoom === "HOST" ? "Host" : "Ứng viên"}
                          micOn={peer.info.micOn}
                          camOn={peer.info.camOn}
                          screenSharing={false}
                          compact
                          isSpeaking={effectiveActiveSpeakerId === peer.info.peerId}
                          onTogglePin={() => setPinnedPeerId(peer.info.peerId)}
                          className="aspect-video w-40 shrink-0 shadow-2xl ring-1 ring-white/20 sm:w-48"
                        />
                      );
                    })}
                  </div>
                )}
              </div>
            </div>
          ) : spotlightPeer ? (
            <div className="relative flex min-h-0 flex-1 overflow-hidden rounded-2xl border border-white/10 bg-[#111217]">
              {hasAnyActiveScreenShare && (
                <div className="absolute top-3 left-3 z-20">
                  <button
                    type="button"
                    onClick={() => setPinnedPeerId(null)}
                    className="inline-flex items-center gap-1.5 rounded-full border border-emerald-400/40 bg-[#14151a]/90 px-3 py-1 text-xs font-medium text-emerald-300 shadow-lg backdrop-blur hover:bg-[#1c1e26]"
                  >
                    <MonitorUp className="h-3.5 w-3.5" />
                    Xem màn hình đang chia sẻ
                  </button>
                </div>
              )}

              {spotlightPeer.type === "self" ? (
                <VideoTile
                  stream={room.localStream}
                  displayName={`${access.displayName} (Bạn)`}
                  roleLabel={isHost ? "Host" : undefined}
                  micOn={room.micOn}
                  camOn={room.camOn}
                  screenSharing={false}
                  muted
                  mirrored={true}
                  isPinned={pinnedPeerId === "self"}
                  onTogglePin={() => setPinnedPeerId((p) => (p === "self" ? null : "self"))}
                  className="h-full w-full rounded-none border-0"
                />
              ) : (
                <VideoTile
                  stream={spotlightPeer.peer.stream}
                  displayName={spotlightPeer.peer.info.displayName}
                  roleLabel={spotlightPeer.peer.info.roleInRoom === "HOST" ? "Host" : "Ứng viên"}
                  micOn={spotlightPeer.peer.info.micOn}
                  camOn={spotlightPeer.peer.info.camOn}
                  screenSharing={false}
                  isSpeaking={effectiveActiveSpeakerId === spotlightPeer.peer.info.peerId}
                  isPinned={pinnedPeerId === spotlightPeer.peer.info.peerId}
                  onTogglePin={() =>
                    setPinnedPeerId((p) =>
                      p === spotlightPeer.peer.info.peerId ? null : spotlightPeer.peer.info.peerId
                    )
                  }
                  className="h-full w-full rounded-none border-0"
                />
              )}

              {/* Floating Top-Right Shunk Cam(s) in Speaker View (Meet style) */}
              <div className="absolute top-3 right-3 z-20 flex flex-col gap-2">
                {spotlightPeer.type !== "self" && (
                  <VideoTile
                    stream={room.localStream}
                    displayName={`${access.displayName} (Bạn)`}
                    roleLabel={isHost ? "Host" : undefined}
                    micOn={room.micOn}
                    camOn={room.camOn}
                    screenSharing={false}
                    compact
                    muted
                    mirrored={true}
                    onTogglePin={() => setPinnedPeerId("self")}
                    className="aspect-video w-40 shrink-0 shadow-2xl ring-1 ring-white/20 sm:w-48"
                  />
                )}
                {room.remotePeers
                  .filter((p) => spotlightPeer.type !== "remote" || p.info.peerId !== spotlightPeer.peer.info.peerId)
                  .map((peer) => (
                    <VideoTile
                      key={peer.info.peerId}
                      stream={peer.stream}
                      displayName={peer.info.displayName}
                      roleLabel={peer.info.roleInRoom === "HOST" ? "Host" : "Ứng viên"}
                      micOn={peer.info.micOn}
                      camOn={peer.info.camOn}
                      screenSharing={false}
                      compact
                      isSpeaking={effectiveActiveSpeakerId === peer.info.peerId}
                      onTogglePin={() => setPinnedPeerId(peer.info.peerId)}
                      className="aspect-video w-40 shrink-0 shadow-2xl ring-1 ring-white/20 sm:w-48"
                    />
                  ))}
              </div>
            </div>
          ) : (
            <div
              className={`grid min-h-0 flex-1 gap-4 ${
                totalParticipantsInRoom <= 1
                  ? "grid-cols-1"
                  : totalParticipantsInRoom === 2
                    ? "grid-cols-1 md:grid-cols-2"
                    : "grid-cols-1 md:grid-cols-2 lg:grid-cols-3"
              }`}
            >
              <VideoTile
                stream={room.localStream}
                displayName={`${access.displayName} (Bạn)`}
                roleLabel={isHost ? "Host" : undefined}
                micOn={room.micOn}
                camOn={room.camOn}
                screenSharing={false}
                muted
                mirrored={true}
                onTogglePin={() => setPinnedPeerId("self")}
                className="h-full min-h-[240px]"
              />
              {room.remotePeers.map((peer) => (
                <VideoTile
                  key={peer.info.peerId}
                  stream={peer.stream}
                  displayName={peer.info.displayName}
                  roleLabel={peer.info.roleInRoom === "HOST" ? "Host" : "Ứng viên"}
                  micOn={peer.info.micOn}
                  camOn={peer.info.camOn}
                  screenSharing={false}
                  onTogglePin={() => setPinnedPeerId(peer.info.peerId)}
                  className="h-full min-h-[240px]"
                />
              ))}
            </div>
          )}
        </div>

        {/* Right Sidebar (Waiting Room / Participants & Chat) */}
        {sidebarOpen && (
          <aside className="flex w-80 shrink-0 flex-col border-l border-white/10 bg-[#14151a]">
            <div className="flex items-center justify-between border-b border-white/10 px-4 py-3">
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => setSidebarTab("participants")}
                  className={`rounded-lg px-3 py-1.5 text-xs font-medium transition ${
                    sidebarTab === "participants"
                      ? "bg-[#f05123] text-white"
                      : "text-white/65 hover:bg-white/5 hover:text-white"
                  }`}
                >
                  Thành viên ({totalParticipantsInRoom})
                  {isHost && room.waitingPeers.length > 0 ? ` • Chờ (${room.waitingPeers.length})` : ""}
                </button>
                <button
                  type="button"
                  onClick={handleOpenChatTab}
                  className={`relative inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                    sidebarTab === "chat"
                      ? "bg-[#f05123] text-white"
                      : "text-white/65 hover:bg-white/5 hover:text-white"
                  }`}
                >
                  Chat
                  {unreadChatCount > 0 && (
                    <span className="inline-flex items-center gap-1 rounded-full bg-red-500 px-1.5 py-0.5 text-[10px] font-bold text-white">
                      <span className="h-1.5 w-1.5 rounded-full bg-white animate-ping" />
                      {unreadChatCount}
                    </span>
                  )}
                </button>
                {isHost && (
                  <button
                    type="button"
                    onClick={() => setSidebarTab("evaluation")}
                    className={`rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                      sidebarTab === "evaluation"
                        ? "bg-[#f05123] text-white"
                        : "text-white/65 hover:bg-white/5 hover:text-white"
                    }`}
                  >
                    Đánh giá
                  </button>
                )}
              </div>
              <button
                type="button"
                onClick={() => setSidebarOpen(false)}
                className="rounded-lg p-1 text-white/50 hover:bg-white/5 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {sidebarTab === "evaluation" && isHost ? (
              <div className="flex-1 space-y-4 overflow-y-auto p-4">
                <div className="rounded-xl border border-white/10 bg-white/5 p-3 space-y-2">
                  <div className="text-xs font-semibold text-white">Hồ sơ ứng viên</div>
                  <div className="text-[11px] text-white/70">
                    {recruitmentDetail?.candidateEmail || access.candidateEmail || "Ứng viên"}
                  </div>
                  {recruitmentDetail?.recruitment?.status && (
                    <div className="text-[11px] text-white/50">
                      Trạng thái đơn: {recruitmentDetail.recruitment.status}
                    </div>
                  )}
                  <div className="flex flex-wrap gap-2 pt-1">
                    {recruitmentDetail?.cvSnapshotUrl && (
                      <button
                        type="button"
                        onClick={() =>
                          void recruitmentApi
                            .openCvSnapshot(access.recruitmentId)
                            .catch((_catchErr) => { if (shouldToastInCatch(_catchErr)) toast.error("Không thể mở snapshot CV"); })
                        }
                        className="inline-flex items-center gap-1 rounded-lg bg-white/10 px-2.5 py-1.5 text-[11px] font-medium text-white hover:bg-white/20 cursor-pointer"
                      >
                        <FileText className="h-3.5 w-3.5 text-[#f05123]" />
                        Xem CV PDF
                        <ExternalLink className="h-3 w-3" />
                      </button>
                    )}
                    <a
                      href={`/hr/applications/${access.recruitmentId}`}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1 rounded-lg bg-white/10 px-2.5 py-1.5 text-[11px] font-medium text-white hover:bg-white/20"
                    >
                      <ClipboardCheck className="h-3.5 w-3.5 text-emerald-400" />
                      Chi tiết đơn
                    </a>
                  </div>
                </div>

                <form onSubmit={(e) => void handleSaveEvaluation(e)} className="space-y-3">
                  {isJobClosed && (
                    <div className="flex items-center gap-2 rounded-xl border border-amber-400/30 bg-amber-500/10 px-3 py-2 text-xs text-amber-200">
                      <Lock className="h-3.5 w-3.5 shrink-0" />
                      <span>Tin tuyển dụng đã đóng/hết hạn — chỉ xem, không thể chấm hoặc sửa điểm.</span>
                    </div>
                  )}
                  {scoreMeta.isScored && (
                    <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-white/10 bg-white/5 px-3 py-2 text-xs">
                      <span className="text-emerald-300 font-medium">
                        Đã chấm ({scoreMeta.editCount}/{scoreMeta.maxEdits} lần sửa)
                      </span>
                      {scoreMeta.isLocked ? (
                        <span className="inline-flex items-center gap-1 rounded-full bg-rose-500/20 px-2 py-0.5 text-[11px] font-semibold text-rose-300">
                          <Lock className="h-3 w-3" /> Đã khóa
                        </span>
                      ) : !isEditingScore ? (
                        <button
                          type="button"
                          onClick={() => setIsEditingScore(true)}
                          className="inline-flex items-center gap-1 rounded-lg border border-amber-400/40 bg-amber-500/15 px-2.5 py-1 text-[11px] font-semibold text-amber-200 hover:bg-amber-500/25"
                        >
                          <Edit3 className="h-3 w-3" />
                          Sửa điểm
                        </button>
                      ) : (
                        <button
                          type="button"
                          onClick={() => {
                            setIsEditingScore(false);
                            setEvalEditReason("");
                          }}
                          className="text-[11px] text-white/60 hover:text-white"
                        >
                          Hủy sửa
                        </button>
                      )}
                    </div>
                  )}
                  {!isJobClosed && (!scoreMeta.isScored || (isEditingScore && !scoreMeta.isLocked)) && (
                    <>
                      <div>
                        <label className="mb-1 block text-xs font-medium text-white/75">
                          Kết quả vòng phỏng vấn
                        </label>
                        <select
                          value={evalResult}
                          onChange={(e) => setEvalResult(e.target.value as InterviewRoundResult)}
                          className="w-full rounded-xl border border-white/10 bg-[#0f1014] px-3 py-2 text-xs text-white focus:border-[#f05123] focus:outline-none"
                        >
                          <option value="PENDING">Đang chờ đánh giá (PENDING)</option>
                          <option value="PASS">Đạt vòng phỏng vấn (PASS)</option>
                          <option value="FAIL">Không đạt (FAIL)</option>
                        </select>
                      </div>

                      <div>
                        <label className="mb-1 block text-xs font-medium text-white/75">
                          Điểm đánh giá (0 - 100)
                        </label>
                        <input
                          type="number"
                          min={0}
                          max={100}
                          value={evalScore}
                          onChange={(e) => setEvalScore(e.target.value)}
                          placeholder="VD: 85"
                          className="w-full rounded-xl border border-white/10 bg-[#0f1014] px-3 py-2 text-xs text-white placeholder:text-white/35 focus:border-[#f05123] focus:outline-none"
                        />
                      </div>

                      <div>
                        <label className="mb-1 block text-xs font-medium text-white/75">
                          Nhận xét phỏng vấn
                        </label>
                        <textarea
                          rows={3}
                          value={evalNote}
                          onChange={(e) => setEvalNote(e.target.value)}
                          placeholder="Ghi chú điểm mạnh, điểm cần cải thiện..."
                          className="w-full rounded-xl border border-white/10 bg-[#0f1014] px-3 py-2 text-xs text-white placeholder:text-white/35 focus:border-[#f05123] focus:outline-none"
                        />
                      </div>

                      {scoreMeta.isScored && (
                        <div>
                          <label className="mb-1 block text-xs font-medium text-amber-200">
                            Lý do sửa điểm <span className="text-rose-400">*</span>
                          </label>
                          <textarea
                            rows={2}
                            required
                            value={evalEditReason}
                            onChange={(e) => setEvalEditReason(e.target.value)}
                            placeholder="Nêu rõ lý do sửa điểm (bắt buộc)..."
                            className="w-full rounded-xl border border-amber-400/40 bg-[#0f1014] px-3 py-2 text-xs text-white placeholder:text-white/35 focus:border-[#f05123] focus:outline-none"
                          />
                        </div>
                      )}

                      <button
                        type="submit"
                        disabled={savingEval}
                        className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#f05123] px-4 py-2.5 text-xs font-semibold text-white transition hover:bg-[#d9451b] disabled:opacity-60"
                      >
                        {savingEval && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                        {scoreMeta.isScored ? "Xác nhận sửa điểm" : "Chấm điểm"}
                      </button>
                    </>
                  )}
                </form>
              </div>
            ) : sidebarTab === "participants" ? (
              <div className="flex-1 space-y-5 overflow-y-auto p-4">
                {isHost && (
                  <div>
                    <div className="mb-2 flex items-center justify-between">
                      <h3 className="text-xs font-semibold uppercase tracking-wider text-amber-300">
                        Phòng chờ ({room.waitingPeers.length})
                      </h3>
                      {room.waitingPeers.length > 1 && (
                        <button
                          type="button"
                          onClick={room.admitAll}
                          className="text-[11px] font-medium text-emerald-400 hover:underline"
                        >
                          Duyệt tất cả
                        </button>
                      )}
                    </div>

                    {room.waitingPeers.length === 0 ? (
                      <p className="rounded-xl border border-dashed border-white/10 p-3 text-xs text-white/45">
                        Chưa có ứng viên nào đang chờ duyệt.
                      </p>
                    ) : (
                      <div className="space-y-2">
                        {room.waitingPeers.map((wp) => (
                          <div
                            key={wp.peerId}
                            className="flex items-center justify-between gap-2 rounded-xl border border-amber-500/20 bg-amber-500/5 p-2.5"
                          >
                            <div className="min-w-0">
                              <p className="truncate text-xs font-medium text-white">{wp.displayName}</p>
                              <p className="text-[11px] text-amber-300/80">Đang chờ duyệt</p>
                            </div>
                            <div className="flex shrink-0 items-center gap-1">
                              <button
                                type="button"
                                onClick={() => room.admitParticipant(wp.peerId)}
                                title="Duyệt vào phòng"
                                className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 px-2 py-1 text-[11px] font-medium text-white hover:bg-emerald-500"
                              >
                                <Check className="h-3 w-3" />
                                Duyệt
                              </button>
                              <button
                                type="button"
                                onClick={() => room.rejectParticipant(wp.peerId)}
                                title="Từ chối"
                                className="rounded-lg bg-red-500/20 p-1.5 text-red-300 hover:bg-red-500/35"
                              >
                                <UserX className="h-3.5 w-3.5" />
                              </button>
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}

                <div>
                  <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-white/55">
                    Đang trong phòng ({totalParticipantsInRoom})
                  </h3>
                  <div className="space-y-2">
                    <div className="flex items-center justify-between rounded-xl border border-white/10 bg-white/5 px-3 py-2">
                      <div className="min-w-0">
                        <p className="truncate text-xs font-medium">{access.displayName} (Bạn)</p>
                        <p className="text-[11px] text-white/50">{isHost ? "Host" : "Ứng viên"}</p>
                      </div>
                      <div className="flex items-center gap-1.5 text-white/60">
                        {room.micOn ? <Mic className="h-3.5 w-3.5 text-emerald-400" /> : <MicOff className="h-3.5 w-3.5 text-red-400" />}
                        {room.camOn ? <Video className="h-3.5 w-3.5 text-emerald-400" /> : <VideoOff className="h-3.5 w-3.5 text-red-400" />}
                      </div>
                    </div>

                    {room.remotePeers.map((peer) => (
                      <div
                        key={peer.info.peerId}
                        className="flex items-center justify-between gap-2 rounded-xl border border-white/10 bg-white/5 px-3 py-2"
                      >
                        <div className="min-w-0">
                          <p className="truncate text-xs font-medium">{peer.info.displayName}</p>
                          <p className="text-[11px] text-white/50">
                            {peer.info.roleInRoom === "HOST" ? "Host" : "Ứng viên"}
                          </p>
                        </div>
                        <div className="flex shrink-0 items-center gap-1.5">
                          {peer.info.micOn ? (
                            <Mic className="h-3.5 w-3.5 text-emerald-400" />
                          ) : (
                            <MicOff className="h-3.5 w-3.5 text-red-400" />
                          )}
                          {isHost && peer.info.roleInRoom !== "HOST" && (
                            <button
                              type="button"
                              onClick={() => room.moveToWaiting(peer.info.peerId)}
                              title="Đưa về phòng chờ"
                              className="rounded-md bg-white/10 px-2 py-1 text-[10px] text-white/80 hover:bg-amber-500/25 hover:text-amber-200"
                            >
                              Ra phòng chờ
                            </button>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            ) : (
              <div className="flex min-h-0 flex-1 flex-col">
                <div className="flex-1 space-y-3 overflow-y-auto p-4">
                  {room.chatMessages.length === 0 ? (
                    <p className="text-center text-xs text-white/45">
                      Chưa có tin nhắn nào. Bạn có thể gửi link bài test hoặc trao đổi tại đây.
                    </p>
                  ) : (
                    room.chatMessages.map((msg) => {
                      const isMine = msg.fromPeerId === room.selfPeerId;
                      return (
                        <div key={msg.id} className={`flex flex-col ${isMine ? "items-end" : "items-start"}`}>
                          <span className="mb-1 text-[10px] text-white/45">
                            {isMine ? "Bạn" : msg.senderName} •{" "}
                            {new Date(msg.sentAt).toLocaleTimeString("vi-VN", {
                              hour: "2-digit",
                              minute: "2-digit",
                            })}
                          </span>
                          <div
                            className={`max-w-[85%] min-w-0 whitespace-pre-wrap break-words [overflow-wrap:anywhere] rounded-xl px-3 py-2 text-xs leading-relaxed ${
                              isMine ? "bg-[#f05123] text-white" : "bg-white/10 text-white/90"
                            }`}
                          >
                            {msg.content}
                          </div>
                        </div>
                      );
                    })
                  )}
                </div>

                <form onSubmit={handleSendChat} className="flex items-end gap-2 border-t border-white/10 p-3">
                  <textarea
                    rows={1}
                    value={chatInput}
                    onChange={(e) => setChatInput(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === "Enter" && !e.shiftKey) {
                        e.preventDefault();
                        if (chatInput.trim()) {
                          room.sendChatMessage(chatInput);
                          setChatInput("");
                        }
                      }
                    }}
                    placeholder="Nhập tin nhắn..."
                    className="max-h-24 min-w-0 flex-1 resize-none overflow-y-auto rounded-xl border border-white/10 bg-black/30 px-3 py-2 text-xs leading-relaxed text-white placeholder:text-white/40 focus:border-[#f05123] focus:outline-none"
                  />
                  <button
                    type="submit"
                    className="shrink-0 rounded-xl bg-[#f05123] px-3 py-2 text-white transition hover:bg-[#d9451b]"
                  >
                    <Send className="h-4 w-4" />
                  </button>
                </form>
              </div>
            )}
          </aside>
        )}
      </div>

      {/* Bottom Controls */}
      <footer className="flex shrink-0 flex-wrap items-center justify-center gap-3 border-t border-white/10 bg-[#14151a] px-6 py-3.5">
        <button
          type="button"
          onClick={room.toggleMic}
          className={`inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-xs font-medium transition ${
            room.micOn ? "bg-white/10 text-white hover:bg-white/15" : "bg-red-500 text-white hover:bg-red-600"
          }`}
        >
          {room.micOn ? <Mic className="h-4 w-4" /> : <MicOff className="h-4 w-4" />}
          {room.micOn ? "Tắt Mic" : "Bật Mic"}
        </button>

        <button
          type="button"
          onClick={room.toggleCam}
          className={`inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-xs font-medium transition ${
            room.camOn ? "bg-white/10 text-white hover:bg-white/15" : "bg-red-500 text-white hover:bg-red-600"
          }`}
        >
          {room.camOn ? <Video className="h-4 w-4" /> : <VideoOff className="h-4 w-4" />}
          {room.camOn ? "Tắt Cam" : "Bật Cam"}
        </button>

        <button
          type="button"
          onClick={() => void room.toggleScreenShare()}
          className={`inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-xs font-medium transition ${
            room.screenSharing
              ? "bg-emerald-600 text-white hover:bg-emerald-500"
              : "bg-white/10 text-white hover:bg-white/15"
          }`}
        >
          {room.screenSharing ? <MonitorOff className="h-4 w-4" /> : <MonitorUp className="h-4 w-4" />}
          {room.screenSharing ? "Dừng chia sẻ" : "Chia sẻ màn hình"}
        </button>

        {isHost && (
          <>
            {recorder.recorderState === "idle" ||
            recorder.recorderState === "ready" ||
            recorder.recorderState === "error" ? (
              <button
                type="button"
                disabled={isJobClosed}
                title={isJobClosed ? "Tin tuyển dụng đã đóng/hết hạn" : undefined}
                onClick={() => void recorder.startRecording()}
                className="inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-red-300 transition hover:bg-red-500/20 disabled:opacity-50 disabled:cursor-not-allowed"
              >
                <Circle className="h-3.5 w-3.5 fill-red-500 text-red-500" />
                Ghi hình
              </button>
            ) : recorder.recorderState === "recording" ? (
              <>
                <button
                  type="button"
                  onClick={recorder.pauseRecording}
                  className="inline-flex items-center gap-2 rounded-xl bg-amber-500/20 px-4 py-2.5 text-xs font-medium text-amber-200 transition hover:bg-amber-500/30"
                >
                  <Pause className="h-4 w-4" />
                  Tạm dừng ghi
                </button>
                <button
                  type="button"
                  onClick={() => void handleStopAndFinalizeRecording()}
                  className="inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-white transition hover:bg-white/15"
                >
                  <Square className="h-3.5 w-3.5 fill-current" />
                  Dừng ghi ({recorder.segmentCount})
                </button>
              </>
            ) : recorder.recorderState === "paused" ? (
              <>
                <button
                  type="button"
                  onClick={recorder.resumeRecording}
                  className="inline-flex items-center gap-2 rounded-xl bg-emerald-600 px-4 py-2.5 text-xs font-medium text-white transition hover:bg-emerald-500"
                >
                  <Play className="h-4 w-4" />
                  Tiếp tục ghi
                </button>
                <button
                  type="button"
                  onClick={() => void handleStopAndFinalizeRecording()}
                  className="inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-white transition hover:bg-white/15"
                >
                  <Square className="h-3.5 w-3.5 fill-current" />
                  Dừng ghi ({recorder.segmentCount})
                </button>
              </>
            ) : (
              <button
                type="button"
                disabled
                className="inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-white/70 opacity-75"
              >
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                Đang xử lý video...
              </button>
            )}
          </>
        )}

        <button
          type="button"
          onClick={handleOpenParticipantsTab}
          className="relative inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-white transition hover:bg-white/15"
        >
          <UserCheck className="h-4 w-4" />
          Thành viên ({totalParticipantsInRoom})
          {isHost && room.waitingPeers.length > 0 && (
            <span className="ml-1 rounded-full bg-amber-500 px-1.5 py-0.5 text-[10px] font-bold text-black">
              +{room.waitingPeers.length}
            </span>
          )}
        </button>

        <button
          type="button"
          onClick={handleOpenChatTab}
          className="relative inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-white transition hover:bg-white/15"
        >
          <MessageSquare className="h-4 w-4" />
          Chat
          {unreadChatCount > 0 && (
            <>
              <span className="absolute -right-1 -top-1 flex h-3 w-3">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-red-400 opacity-75" />
                <span className="relative inline-flex h-3 w-3 rounded-full bg-red-500" />
              </span>
              <span className="ml-1 rounded-full bg-red-500 px-1.5 py-0.5 text-[10px] font-bold text-white">
                {unreadChatCount}
              </span>
            </>
          )}
        </button>

        <button
          type="button"
          disabled={endingInterview}
          onClick={() => void handleLeave()}
          className="inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2.5 text-xs font-medium text-red-300 transition hover:bg-red-500/20 disabled:opacity-60 cursor-pointer"
        >
          <PhoneOff className="h-4 w-4" />
          Rời phòng
        </button>

        {isHost && (
          <button
            type="button"
            disabled={endingInterview || isJobClosed}
            title={isJobClosed ? "Tin tuyển dụng đã đóng/hết hạn" : undefined}
            onClick={() => void handleEndInterviewForAll()}
            className="inline-flex items-center gap-2 rounded-xl bg-red-600 px-4 py-2.5 text-xs font-semibold text-white transition hover:bg-red-500 disabled:opacity-60 disabled:cursor-not-allowed cursor-pointer"
          >
            {endingInterview && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
            Kết thúc phỏng vấn
          </button>
        )}
      </footer>
    </div>
  );
}
