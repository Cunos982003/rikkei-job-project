import { useCallback, useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import type { InterviewRoomAccess } from "@/api/endpoints/interviews.api";
import { shouldToastInCatch } from "@/utils/jobSafety";

export type RoomPhase =
  | "lobby"
  | "connecting"
  | "waiting"
  | "in_room"
  | "rejected"
  | "ended";

export interface RoomPeerInfo {
  peerId: string;
  userId: string;
  roleInRoom: "HOST" | "PARTICIPANT" | string;
  displayName: string;
  micOn: boolean;
  camOn: boolean;
  screenSharing: boolean;
  screenStreamId?: string | null;
  joinedAt?: string;
}

export interface RoomChatMessage {
  id: string;
  fromPeerId: string;
  senderName: string;
  roleInRoom: string;
  content: string;
  sentAt: string;
}

interface RemotePeerState {
  info: RoomPeerInfo;
  stream: MediaStream | null;
  screenStream: MediaStream | null;
}

function buildWebSocketUrl(access: InterviewRoomAccess): string {
  const configuredBase = import.meta.env.VITE_RECRUITMENT_WS_URL as string | undefined;
  const path = access.wsPath || "/ws/interviews";
  if (configuredBase && configuredBase.trim()) {
    const clean = configuredBase.replace(/\/+$/, "");
    return `${clean}${path}`;
  }
  const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
  return `${protocol}//${window.location.host}${path}`;
}

function buildWebSocketProtocols(access: InterviewRoomAccess): string[] {
  return ["rikkei-meet", `bearer.${access.roomToken}`];
}

function toRtcIceServers(access: InterviewRoomAccess | null): RTCIceServer[] {
  if (!access?.iceServers?.length) {
    return [{ urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] }];
  }
  return access.iceServers.map((s) => ({
    urls: s.urls,
    ...(s.username ? { username: s.username } : {}),
    ...(s.credential ? { credential: s.credential } : {}),
  }));
}

export function useInterviewWebRtcRoom(access: InterviewRoomAccess | null) {
  const [roomPhase, setRoomPhase] = useState<RoomPhase>("lobby");
  const [statusReason, setStatusReason] = useState<string | null>(null);
  const [selfPeerId, setSelfPeerId] = useState<string | null>(null);
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(true);
  const [screenSharing, setScreenSharing] = useState(false);
  const [deviceWarning, setDeviceWarning] = useState<string | null>(null);

  const [localStream, setLocalStream] = useState<MediaStream | null>(null);
  const [screenStream, setScreenStream] = useState<MediaStream | null>(null);
  const [remotePeers, setRemotePeers] = useState<Record<string, RemotePeerState>>({});
  const [participatedPeers, setParticipatedPeers] = useState<RoomPeerInfo[]>([]);
  const [waitingPeers, setWaitingPeers] = useState<RoomPeerInfo[]>([]);
  const [chatMessages, setChatMessages] = useState<RoomChatMessage[]>([]);
  const [roomRecordingActive, setRoomRecordingActive] = useState(false);

  const wsRef = useRef<WebSocket | null>(null);
  const localStreamRef = useRef<MediaStream | null>(null);
  const screenStreamRef = useRef<MediaStream | null>(null);
  const peerConnectionsRef = useRef<Map<string, RTCPeerConnection>>(new Map());
  const screenSendersRef = useRef<Map<string, RTCRtpSender>>(new Map());
  const remoteStreamsMapRef = useRef<Map<string, Map<string, MediaStream>>>(new Map());
  const resolvedMediaStreamsRef = useRef<
    Map<
      string,
      {
        camKey: string;
        camStream: MediaStream | null;
        screenKey: string;
        screenStream: MediaStream | null;
      }
    >
  >(new Map());
  const pendingIceRef = useRef<Map<string, RTCIceCandidateInit[]>>(new Map());
  const pendingNegotiationRef = useRef<Set<string>>(new Set());
  const peerNamesRef = useRef<Map<string, string>>(new Map());
  const wsMessageQueueRef = useRef<Promise<void>>(Promise.resolve());
  const micOnRef = useRef(true);
  const camOnRef = useRef(true);
  const screenSharingRef = useRef(false);
  const accessRef = useRef<InterviewRoomAccess | null>(access);
  const selfPeerIdRef = useRef<string | null>(null);
  const epochRef = useRef(0);
  const initPromiseRef = useRef<Promise<void> | null>(null);
  const intentionalCloseRef = useRef(false);
  const wsReconnectAttemptsRef = useRef(0);
  const wsReconnectTimerRef = useRef<number | null>(null);
  const connectSocketRef = useRef<(isRetry: boolean) => void>(() => {});

  const clearReconnectTimer = useCallback(() => {
    if (wsReconnectTimerRef.current !== null) {
      window.clearTimeout(wsReconnectTimerRef.current);
      wsReconnectTimerRef.current = null;
    }
  }, []);

  useEffect(() => {
    accessRef.current = access;
  }, [access]);

  useEffect(() => {
    selfPeerIdRef.current = selfPeerId;
  }, [selfPeerId]);

  const sendSignal = useCallback((payload: Record<string, unknown>) => {
    const ws = wsRef.current;
    if (ws && ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify(payload));
    }
  }, []);

  const syncMediaState = useCallback(
    (nextMic: boolean, nextCam: boolean, nextScreen: boolean, nextScreenStreamId?: string | null) => {
      const resolvedScreenStreamId = nextScreen
        ? (nextScreenStreamId ?? screenStreamRef.current?.id ?? null)
        : null;
      sendSignal({
        type: "MEDIA_STATE",
        micOn: nextMic,
        camOn: nextCam,
        screenSharing: nextScreen,
        screenStreamId: resolvedScreenStreamId,
      });
    },
    [sendSignal]
  );

  const resolvePeerStreams = useCallback(
    (peerId: string, info: RoomPeerInfo): { stream: MediaStream | null; screenStream: MediaStream | null } => {
      const streamMap = remoteStreamsMapRef.current.get(peerId);
      if (!streamMap || streamMap.size === 0) {
        return { stream: null, screenStream: null };
      }

      const liveStreams: MediaStream[] = [];
      for (const [id, s] of streamMap.entries()) {
        const liveTracks = s.getTracks().filter((t) => t.readyState !== "ended");
        if (liveTracks.length === 0) {
          streamMap.delete(id);
        } else {
          liveStreams.push(s);
        }
      }
      if (liveStreams.length === 0) {
        return { stream: null, screenStream: null };
      }

      let screenStream: MediaStream | null = null;
      if (info.screenSharing) {
        if (info.screenStreamId && streamMap.has(info.screenStreamId)) {
          screenStream = streamMap.get(info.screenStreamId) ?? null;
        } else if (liveStreams.length >= 2) {
          screenStream =
            [...liveStreams].reverse().find((s) => s.getAudioTracks().length === 0 && s.getVideoTracks().length > 0) ??
            liveStreams[liveStreams.length - 1];
        } else if (!info.camOn && liveStreams[0].getAudioTracks().length === 0) {
          screenStream = liveStreams[0];
        }
      }

      const camCandidates = liveStreams.filter((s) => s.id !== screenStream?.id);
      const camStream =
        camCandidates.find((s) => s.getAudioTracks().length > 0 || s.getVideoTracks().length > 0) ??
        camCandidates[0] ??
        null;

      const camTracks = camStream ? camStream.getTracks() : [];
      const screenTracks = screenStream ? screenStream.getTracks() : [];
      const camKey = camTracks.map((t) => t.id).sort().join("|");
      const screenKey = screenTracks.map((t) => t.id).sort().join("|");
      const prev = resolvedMediaStreamsRef.current.get(peerId);

      const stableCam = camStream
        ? prev && prev.camStream && prev.camKey === camKey
          ? prev.camStream
          : new MediaStream(camTracks)
        : null;
      const stableScreen = screenStream
        ? prev && prev.screenStream && prev.screenKey === screenKey
          ? prev.screenStream
          : new MediaStream(screenTracks)
        : null;

      resolvedMediaStreamsRef.current.set(peerId, {
        camKey,
        camStream: stableCam,
        screenKey,
        screenStream: stableScreen,
      });

      return {
        stream: stableCam,
        screenStream: stableScreen,
      };
    },
    []
  );

  const recordParticipatedPeers = useCallback((peers: RoomPeerInfo[]) => {
    if (!peers.length) return;
    setParticipatedPeers((prev) => {
      const byUser = new Map(prev.map((p) => [p.userId || p.peerId, p]));
      for (const peer of peers) {
        if (peer.roleInRoom !== "HOST") {
          byUser.set(peer.userId || peer.peerId, peer);
        }
      }
      return Array.from(byUser.values());
    });
  }, []);

  const closePeerConnection = useCallback((peerId: string) => {
    const pc = peerConnectionsRef.current.get(peerId);
    if (pc) {
      pc.onicecandidate = null;
      pc.ontrack = null;
      pc.onconnectionstatechange = null;
      pc.onsignalingstatechange = null;
      pc.close();
      peerConnectionsRef.current.delete(peerId);
    }
    pendingIceRef.current.delete(peerId);
    pendingNegotiationRef.current.delete(peerId);
    screenSendersRef.current.delete(peerId);
    remoteStreamsMapRef.current.delete(peerId);
    resolvedMediaStreamsRef.current.delete(peerId);
    peerNamesRef.current.delete(peerId);
    setRemotePeers((prev) => {
      if (!(peerId in prev)) return prev;
      const next = { ...prev };
      delete next[peerId];
      return next;
    });
  }, []);

  const closeAllPeerConnections = useCallback(() => {
    for (const peerId of Array.from(peerConnectionsRef.current.keys())) {
      closePeerConnection(peerId);
    }
    setRemotePeers({});
  }, [closePeerConnection]);

  const stopScreenTrackOnly = useCallback(async () => {
    const currentScreen = screenStreamRef.current;
    if (currentScreen) {
      currentScreen.getTracks().forEach((t) => t.stop());
      screenStreamRef.current = null;
      setScreenStream(null);
    }
    for (const [peerId, pc] of peerConnectionsRef.current.entries()) {
      if (pc.signalingState === "closed") {
        screenSendersRef.current.delete(peerId);
        continue;
      }
      const screenSender = screenSendersRef.current.get(peerId);
      if (screenSender) {
        screenSendersRef.current.delete(peerId);
        try {
          pc.removeTrack(screenSender);
          if (pc.signalingState === "stable") {
            const offer = await pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: true });
            await pc.setLocalDescription(offer);
            sendSignal({ type: "OFFER", targetPeerId: peerId, sdp: offer });
          } else {
            pendingNegotiationRef.current.add(peerId);
          }
        } catch (err) {
          console.warn(`Failed to remove screen track for peer ${peerId}`, err);
        }
      }
    }
    screenSharingRef.current = false;
    setScreenSharing(false);
    syncMediaState(micOnRef.current, camOnRef.current, false, null);
  }, [sendSignal, syncMediaState]);

  const sendOfferForPeer = useCallback(
    async (peerId: string, pc: RTCPeerConnection) => {
      if (pc.signalingState !== "stable") return;
      try {
        const offer = await pc.createOffer({
          offerToReceiveAudio: true,
          offerToReceiveVideo: true,
        });
        await pc.setLocalDescription(offer);
        sendSignal({
          type: "OFFER",
          targetPeerId: peerId,
          sdp: offer,
        });
      } catch (err) {
        console.error("Failed to create WebRTC offer", err);
      }
    },
    [sendSignal]
  );

  const requestPeerRenegotiation = useCallback(
    async (peerId: string, pc: RTCPeerConnection) => {
      if (pc.signalingState === "closed") return;
      if (pc.signalingState === "stable") {
        pendingNegotiationRef.current.delete(peerId);
        await sendOfferForPeer(peerId, pc);
      } else {
        pendingNegotiationRef.current.add(peerId);
      }
    },
    [sendOfferForPeer]
  );

  const attachTrackToPeerAndRenegotiate = useCallback(
    async (
      peerId: string,
      pc: RTCPeerConnection,
      kind: "audio" | "video",
      newTrack: MediaStreamTrack,
      ownerStream: MediaStream
    ) => {
      if (pc.signalingState === "closed") return;
      const screenSender = screenSendersRef.current.get(peerId);
      const existingSender = pc.getSenders().find((s) => s !== screenSender && s.track?.kind === kind);
      const transceiver = pc
        .getTransceivers()
        .find((t) => t.sender !== screenSender && t.receiver.track?.kind === kind);
      const sender = existingSender ?? transceiver?.sender;
      let needsRenegotiation = false;

      try {
        if (sender) {
          const hadTrack = Boolean(sender.track);
          if (
            transceiver &&
            (transceiver.direction === "recvonly" || transceiver.direction === "inactive")
          ) {
            transceiver.direction = "sendrecv";
            needsRenegotiation = true;
          } else if (!hadTrack) {
            needsRenegotiation = true;
          }
          await sender.replaceTrack(newTrack);
        } else {
          pc.addTrack(newTrack, ownerStream);
          needsRenegotiation = true;
        }
      } catch (err) {
        console.warn(`Failed to update ${kind} track for peer ${peerId}`, err);
        return;
      }

      if (needsRenegotiation) {
        await requestPeerRenegotiation(peerId, pc);
      }
    },
    [requestPeerRenegotiation]
  );

  const createPeerConnection = useCallback(
    (peerInfo: RoomPeerInfo, isFallback = false): RTCPeerConnection => {
      const existing = peerConnectionsRef.current.get(peerInfo.peerId);
      if (existing) {
        if (!isFallback) {
          peerNamesRef.current.set(peerInfo.peerId, peerInfo.displayName);
          setRemotePeers((prev) => {
            const current = prev[peerInfo.peerId];
            if (!current) return prev;
            return {
              ...prev,
              [peerInfo.peerId]: {
                ...current,
                info: peerInfo,
              },
            };
          });
        }
        return existing;
      }

      peerNamesRef.current.set(peerInfo.peerId, peerInfo.displayName);
      const pc = new RTCPeerConnection({
        iceServers: toRtcIceServers(accessRef.current),
      });

      const audioTrack = localStreamRef.current?.getAudioTracks()[0] ?? null;
      if (audioTrack && localStreamRef.current) {
        pc.addTrack(audioTrack, localStreamRef.current);
      }
      const camVideoTrack = localStreamRef.current?.getVideoTracks()[0] ?? null;
      if (camVideoTrack && localStreamRef.current) {
        pc.addTrack(camVideoTrack, localStreamRef.current);
      }
      const activeScreenTrack = screenStreamRef.current?.getVideoTracks().find((t) => t.readyState === "live");
      if (activeScreenTrack && screenStreamRef.current) {
        const screenSender = pc.addTrack(activeScreenTrack, screenStreamRef.current);
        screenSendersRef.current.set(peerInfo.peerId, screenSender);
      }

      pc.onicecandidate = (event) => {
        if (event.candidate) {
          sendSignal({
            type: "ICE_CANDIDATE",
            targetPeerId: peerInfo.peerId,
            candidate: event.candidate.toJSON(),
          });
        }
      };

      pc.ontrack = (event) => {
        const incomingStream = event.streams[0];
        let streamMap = remoteStreamsMapRef.current.get(peerInfo.peerId);
        if (!streamMap) {
          streamMap = new Map();
          remoteStreamsMapRef.current.set(peerInfo.peerId, streamMap);
        }
        if (incomingStream) {
          streamMap.set(incomingStream.id, incomingStream);
          const syncStreamState = () => {
            setRemotePeers((prev) => {
              const cur = prev[peerInfo.peerId];
              if (!cur) return prev;
              const resolved = resolvePeerStreams(peerInfo.peerId, cur.info);
              return { ...prev, [peerInfo.peerId]: { ...cur, ...resolved } };
            });
          };
          incomingStream.onremovetrack = syncStreamState;
          incomingStream.onaddtrack = syncStreamState;
        } else {
          const fallbackId = `fallback-${peerInfo.peerId}`;
          const existingFallback = streamMap.get(fallbackId) ?? new MediaStream();
          if (!existingFallback.getTracks().some((t) => t.id === event.track.id)) {
            existingFallback.addTrack(event.track);
          }
          streamMap.set(fallbackId, existingFallback);
        }

        event.track.onended = () => {
          setRemotePeers((prev) => {
            const cur = prev[peerInfo.peerId];
            if (!cur) return prev;
            const resolved = resolvePeerStreams(peerInfo.peerId, cur.info);
            return { ...prev, [peerInfo.peerId]: { ...cur, ...resolved } };
          });
        };

        setRemotePeers((prev) => {
          const current = prev[peerInfo.peerId];
          const info = current?.info ?? peerInfo;
          const resolved = resolvePeerStreams(peerInfo.peerId, info);
          return {
            ...prev,
            [peerInfo.peerId]: {
              info,
              ...resolved,
            },
          };
        });
      };

      pc.onconnectionstatechange = () => {
        if (pc.connectionState === "failed") {
          const name = peerNamesRef.current.get(peerInfo.peerId) || peerInfo.displayName;
          toast.error(`Kết nối tới ${name} bị gián đoạn`);
        }
      };

      pc.onsignalingstatechange = () => {
        if (
          pc.signalingState === "stable" &&
          pendingNegotiationRef.current.has(peerInfo.peerId)
        ) {
          pendingNegotiationRef.current.delete(peerInfo.peerId);
          void sendOfferForPeer(peerInfo.peerId, pc);
        }
      };

      peerConnectionsRef.current.set(peerInfo.peerId, pc);
      setRemotePeers((prev) => ({
        ...prev,
        [peerInfo.peerId]: {
          info: peerInfo,
          stream: prev[peerInfo.peerId]?.stream ?? null,
          screenStream: prev[peerInfo.peerId]?.screenStream ?? null,
        },
      }));
      return pc;
    },
    [resolvePeerStreams, sendOfferForPeer, sendSignal]
  );

  const flushPendingIce = useCallback(async (peerId: string, pc: RTCPeerConnection) => {
    const queued = pendingIceRef.current.get(peerId);
    if (!queued?.length) return;
    pendingIceRef.current.delete(peerId);
    for (const cand of queued) {
      try {
        await pc.addIceCandidate(new RTCIceCandidate(cand));
      } catch {
        // Ignore stale ICE candidate
      }
    }
  }, []);

  const initiateOfferToPeer = useCallback(
    async (peerInfo: RoomPeerInfo) => {
      const pc = createPeerConnection(peerInfo);
      await sendOfferForPeer(peerInfo.peerId, pc);
    },
    [createPeerConnection, sendOfferForPeer]
  );

  const initPreviewDevices = useCallback(async () => {
    const hasLiveTrack = localStreamRef.current?.getTracks().some((t) => t.readyState === "live");
    if (hasLiveTrack) return;
    if (initPromiseRef.current) {
      await initPromiseRef.current;
      return;
    }

    const epoch = epochRef.current;
    const run = (async () => {
      setDeviceWarning(null);
      if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
        if (epoch !== epochRef.current) return;
        micOnRef.current = false;
        camOnRef.current = false;
        setMicOn(false);
        setCamOn(false);
        setDeviceWarning(
          "Trình duyệt yêu cầu kết nối HTTPS (hoặc localhost) để bật Camera, Micro và Chia sẻ màn hình. Bạn vẫn có thể vào phòng ở chế độ nghe & chat."
        );
        return;
      }
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: true });
        if (epoch !== epochRef.current) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        localStreamRef.current = stream;
        setLocalStream(stream);
        micOnRef.current = true;
        camOnRef.current = true;
        setMicOn(true);
        setCamOn(true);
      } catch {
        try {
          const audioOnly = await navigator.mediaDevices.getUserMedia({ video: false, audio: true });
          if (epoch !== epochRef.current) {
            audioOnly.getTracks().forEach((t) => t.stop());
            return;
          }
          localStreamRef.current = audioOnly;
          setLocalStream(audioOnly);
          micOnRef.current = true;
          camOnRef.current = false;
          setMicOn(true);
          setCamOn(false);
          setDeviceWarning("Không tìm thấy hoặc chưa cấp quyền Camera. Bạn vẫn có thể tham gia bằng Micro.");
        } catch {
          if (epoch !== epochRef.current) return;
          micOnRef.current = false;
          camOnRef.current = false;
          setMicOn(false);
          setCamOn(false);
          setDeviceWarning("Không thể truy cập Camera/Micro. Bạn vẫn có thể vào phòng ở chế độ nghe & chat.");
        }
      }
    })();

    initPromiseRef.current = run;
    try {
      await run;
    } finally {
      if (initPromiseRef.current === run) {
        initPromiseRef.current = null;
      }
    }
  }, []);

  const connectSocket = useCallback(
    (isRetry: boolean) => {
      if (!accessRef.current) return;
      if (
        wsRef.current &&
        (wsRef.current.readyState === WebSocket.OPEN ||
          wsRef.current.readyState === WebSocket.CONNECTING)
      ) {
        return;
      }

      if (!isRetry) {
        setStatusReason(null);
      }
      setRoomPhase("connecting");
      intentionalCloseRef.current = false;

      const ws = new WebSocket(
        buildWebSocketUrl(accessRef.current),
        buildWebSocketProtocols(accessRef.current)
      );
      wsRef.current = ws;
      wsMessageQueueRef.current = Promise.resolve();

      ws.onopen = () => {
        if (isRetry) {
          toast.success("Đã kết nối lại phòng phỏng vấn");
        }
        wsReconnectAttemptsRef.current = 0;
        clearReconnectTimer();
        syncMediaState(micOnRef.current, camOnRef.current, screenSharingRef.current);
      };

    const processWsMessage = async (event: MessageEvent) => {
      if (wsRef.current !== ws) {
        return;
      }
      let data: Record<string, unknown>;
      try {
        data = JSON.parse(event.data as string) as Record<string, unknown>;
      } catch {
        return;
      }

      const type = data.type as string;
      switch (type) {
        case "ROOM_STATE": {
          const status = data.status as string;
          setSelfPeerId((data.selfPeerId as string) ?? null);
          const waiting = (data.waitingPeers as RoomPeerInfo[]) ?? [];
          setWaitingPeers(waiting);
          setRoomRecordingActive(Boolean(data.recordingActive));

          if (status === "ADMITTED") {
            setRoomPhase("in_room");
            const admitted = (data.admittedPeers as RoomPeerInfo[]) ?? [];
            recordParticipatedPeers(admitted);
            for (const peer of admitted) {
              await initiateOfferToPeer(peer);
            }
          } else {
            setRoomPhase("waiting");
          }
          break;
        }

        case "ADMITTED": {
          setStatusReason(null);
          setSelfPeerId((data.selfPeerId as string) ?? null);
          setRoomPhase("in_room");
          setRoomRecordingActive(Boolean(data.recordingActive));
          toast.success("Nhà tuyển dụng đã duyệt bạn vào phòng phỏng vấn");
          const admitted = (data.admittedPeers as RoomPeerInfo[]) ?? [];
          recordParticipatedPeers(admitted);
          for (const peer of admitted) {
            await initiateOfferToPeer(peer);
          }
          break;
        }

        case "MOVED_TO_WAITING": {
          closeAllPeerConnections();
          if (screenSharingRef.current) {
            await stopScreenTrackOnly();
          }
          setStatusReason((data.reason as string) || "Nhà tuyển dụng đã chuyển bạn về phòng chờ");
          setRoomPhase("waiting");
          toast.info("Bạn đã được chuyển về phòng chờ");
          break;
        }

        case "REJECTED": {
          clearReconnectTimer();
          wsReconnectAttemptsRef.current = 0;
          intentionalCloseRef.current = true;
          closeAllPeerConnections();
          setStatusReason((data.reason as string) || "Yêu cầu tham gia phòng đã bị từ chối");
          setRoomPhase("rejected");
          ws.close();
          break;
        }

        case "HOST_ALREADY_IN_ROOM": {
          clearReconnectTimer();
          wsReconnectAttemptsRef.current = 0;
          intentionalCloseRef.current = true;
          closeAllPeerConnections();
          const msg =
            (data.message as string) ||
            "Phòng phỏng vấn hiện đã có người phỏng vấn rồi.";
          setStatusReason(msg);
          setRoomPhase("rejected");
          toast.error(msg);
          ws.close();
          break;
        }

        case "ROOM_ENDED": {
          clearReconnectTimer();
          wsReconnectAttemptsRef.current = 0;
          intentionalCloseRef.current = true;
          closeAllPeerConnections();
          if (screenSharingRef.current) {
            await stopScreenTrackOnly();
          }
          setStatusReason("Buổi phỏng vấn đã kết thúc");
          setRoomPhase("ended");
          ws.close();
          break;
        }

        case "WAITING_LIST_UPDATED": {
          setWaitingPeers((data.waitingPeers as RoomPeerInfo[]) ?? []);
          break;
        }

        case "PEER_JOINED": {
          const peer = data.peer as RoomPeerInfo | undefined;
          if (peer) {
            recordParticipatedPeers([peer]);
            createPeerConnection(peer);
            toast.info(`${peer.displayName} đã tham gia phòng`);
          }
          break;
        }

        case "PEER_LEFT": {
          const peerId = data.peerId as string | undefined;
          if (peerId) {
            closePeerConnection(peerId);
          }
          break;
        }

        case "MEDIA_STATE": {
          const peerId = data.peerId as string | undefined;
          if (!peerId) break;
          setRemotePeers((prev) => {
            const current = prev[peerId];
            if (!current) return prev;
            const nextInfo: RoomPeerInfo = {
              ...current.info,
              micOn: Boolean(data.micOn),
              camOn: Boolean(data.camOn),
              screenSharing: Boolean(data.screenSharing),
              screenStreamId: data.screenSharing
                ? ((data.screenStreamId as string | null | undefined) ?? current.info.screenStreamId ?? null)
                : null,
            };
            const resolved = resolvePeerStreams(peerId, nextInfo);
            return {
              ...prev,
              [peerId]: {
                info: nextInfo,
                ...resolved,
              },
            };
          });
          break;
        }

        case "SCREEN_SHARE_PREEMPTED": {
          const byName = (data.byDisplayName as string) || "Thành viên khác";
          if (screenSharingRef.current) {
            await stopScreenTrackOnly();
            toast.info(`${byName} đang chia sẻ màn hình`);
          }
          break;
        }

        case "OFFER": {
          const fromPeerId = data.fromPeerId as string;
          const sdp = data.sdp as RTCSessionDescriptionInit;
          if (!fromPeerId || !sdp) break;
          const existingPeer = remotePeersRefFallback(fromPeerId);
          const pc = createPeerConnection(existingPeer, true);
          try {
            if (pc.signalingState === "have-local-offer") {
              const polite = (selfPeerIdRef.current ?? "") < fromPeerId;
              if (!polite) {
                break;
              }
              await pc.setLocalDescription({ type: "rollback" });
            }
            await pc.setRemoteDescription(new RTCSessionDescription(sdp));
            await flushPendingIce(fromPeerId, pc);
            const answer = await pc.createAnswer();
            await pc.setLocalDescription(answer);
            sendSignal({
              type: "ANSWER",
              targetPeerId: fromPeerId,
              sdp: answer,
            });
            // Renegotiate if local side already holds extra tracks (e.g., active screen share when late peer joined)
            const hasUnnegotiatedLocalTrack = pc
              .getTransceivers()
              .some((t) => Boolean(t.sender.track) && t.mid === null);
            if (hasUnnegotiatedLocalTrack) {
              await requestPeerRenegotiation(fromPeerId, pc);
            }
          } catch (err) {
            console.error("Failed handling WebRTC OFFER", err);
          }
          break;
        }

        case "ANSWER": {
          const fromPeerId = data.fromPeerId as string;
          const sdp = data.sdp as RTCSessionDescriptionInit;
          const pc = peerConnectionsRef.current.get(fromPeerId);
          if (pc && sdp) {
            try {
              await pc.setRemoteDescription(new RTCSessionDescription(sdp));
              await flushPendingIce(fromPeerId, pc);
              const hasUnnegotiatedLocalTrack = pc
                .getTransceivers()
                .some((t) => Boolean(t.sender.track) && t.mid === null);
              if (hasUnnegotiatedLocalTrack) {
                await requestPeerRenegotiation(fromPeerId, pc);
              }
            } catch (err) {
              console.error("Failed handling WebRTC ANSWER", err);
            }
          }
          break;
        }

        case "ICE_CANDIDATE": {
          const fromPeerId = data.fromPeerId as string;
          const candidate = data.candidate as RTCIceCandidateInit;
          if (!fromPeerId || !candidate) break;
          const pc = peerConnectionsRef.current.get(fromPeerId);
          if (pc && pc.remoteDescription) {
            try {
              await pc.addIceCandidate(new RTCIceCandidate(candidate));
            } catch {
              // Ignore invalid candidate
            }
          } else {
            const list = pendingIceRef.current.get(fromPeerId) ?? [];
            list.push(candidate);
            pendingIceRef.current.set(fromPeerId, list);
          }
          break;
        }

        case "CHAT_MESSAGE": {
          const chatMsg: RoomChatMessage = {
            id: (data.id as string) || `${Date.now()}`,
            fromPeerId: (data.fromPeerId as string) || "",
            senderName: (data.senderName as string) || "Thành viên",
            roleInRoom: (data.roleInRoom as string) || "PARTICIPANT",
            content: (data.content as string) || "",
            sentAt: (data.sentAt as string) || new Date().toISOString(),
          };
          setChatMessages((prev) => [...prev, chatMsg]);
          break;
        }

        case "RECORDING_STATE": {
          setRoomRecordingActive(Boolean(data.recordingActive));
          break;
        }

        case "ROOM_CLOSED": {
          clearReconnectTimer();
          wsReconnectAttemptsRef.current = 0;
          intentionalCloseRef.current = true;
          closeAllPeerConnections();
          setRoomPhase("ended");
          toast.info((data.reason as string) || "Buổi phỏng vấn đã kết thúc");
          break;
        }

        case "ERROR": {
          const msg = data.message as string;
          if (msg) toast.error(msg);
          break;
        }
      }
    };

    ws.onmessage = (event) => {
      wsMessageQueueRef.current = wsMessageQueueRef.current
        .catch(() => undefined)
        .then(() => processWsMessage(event));
    };

    ws.onerror = () => {
      // Lỗi sẽ được xử lý tập trung tại ws.onclose (kèm retry có backoff nếu mất mạng tạm thời)
    };

    ws.onclose = (event) => {
      if (wsRef.current === ws) {
        wsRef.current = null;
      }
      if (event.code === 4000 || event.code === 4008) {
        clearReconnectTimer();
        wsReconnectAttemptsRef.current = 0;
        intentionalCloseRef.current = true;
        closeAllPeerConnections();
        if (event.code === 4008) {
          setStatusReason(event.reason || "Buổi phỏng vấn đã kết thúc");
        }
        setRoomPhase("ended");
        return;
      }
      if (intentionalCloseRef.current) {
        return;
      }

      closeAllPeerConnections();

      if (wsReconnectAttemptsRef.current < 3 && accessRef.current) {
        const attempt = wsReconnectAttemptsRef.current + 1;
        wsReconnectAttemptsRef.current = attempt;
        const delayMs = 1000 * Math.pow(2, attempt - 1);
        if (attempt === 1) {
          toast.info("Mất kết nối tạm thời, đang thử kết nối lại phòng phỏng vấn...");
        }
        setRoomPhase("connecting");
        clearReconnectTimer();
        wsReconnectTimerRef.current = window.setTimeout(() => {
          wsReconnectTimerRef.current = null;
          if (!intentionalCloseRef.current) {
            connectSocketRef.current(true);
          }
        }, delayMs);
        return;
      }

      clearReconnectTimer();
      wsReconnectAttemptsRef.current = 0;
      setRoomPhase("lobby");
      toast.error("Mất kết nối máy chủ phòng họp. Vui lòng bấm tham gia lại.");
    };

    function remotePeersRefFallback(peerId: string): RoomPeerInfo {
      return {
        peerId,
        userId: peerId,
        roleInRoom: "PARTICIPANT",
        displayName: "Thành viên",
        micOn: true,
        camOn: true,
        screenSharing: false,
      };
    }
  }, [
    clearReconnectTimer,
    closeAllPeerConnections,
    closePeerConnection,
    createPeerConnection,
    flushPendingIce,
    initiateOfferToPeer,
    recordParticipatedPeers,
    requestPeerRenegotiation,
    resolvePeerStreams,
    sendSignal,
    stopScreenTrackOnly,
    syncMediaState,
  ]);

  useEffect(() => {
    connectSocketRef.current = connectSocket;
  }, [connectSocket]);

  const joinRoom = useCallback(() => {
    clearReconnectTimer();
    wsReconnectAttemptsRef.current = 0;
    connectSocket(false);
  }, [clearReconnectTimer, connectSocket]);

  const acquireAndAttachTrack = useCallback(
    async (kind: "audio" | "video"): Promise<boolean> => {
      if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
        toast.error("Trình duyệt yêu cầu kết nối HTTPS (hoặc localhost) để bật Camera/Micro.");
        return false;
      }

      const label = kind === "audio" ? "Micro" : "Camera";
      let capturedStream: MediaStream;
      try {
        capturedStream = await navigator.mediaDevices.getUserMedia(
          kind === "audio" ? { audio: true, video: false } : { video: true, audio: false }
        );
      } catch (err) {
        const errName = err instanceof DOMException ? err.name : "";
        if (errName === "NotAllowedError" || errName === "PermissionDeniedError") {
          if (shouldToastInCatch(err)) {
            toast.error(`Trình duyệt đang chặn quyền ${label}. Vui lòng cấp quyền trong thanh địa chỉ.`);
          }
        } else if (errName === "NotReadableError" || errName === "TrackStartError") {
          if (shouldToastInCatch(err)) {
            toast.error(`${label} đang được sử dụng bởi ứng dụng hoặc tab khác.`);
          }
        } else if (errName === "NotFoundError" || errName === "DevicesNotFoundError") {
          toast.info(`Không tìm thấy thiết bị ${label} khả dụng.`);
        } else {
          if (shouldToastInCatch(err)) {
            toast.error(`Không thể bật ${label}.`);
          }
        }
        return false;
      }

      const newTrack = kind === "audio" ? capturedStream.getAudioTracks()[0] : capturedStream.getVideoTracks()[0];
      if (!newTrack) {
        capturedStream.getTracks().forEach((t) => t.stop());
        toast.info(`Không tìm thấy thiết bị ${label} khả dụng.`);
        return false;
      }

      const existingTracks = localStreamRef.current?.getTracks() ?? [];
      const keptTracks = existingTracks.filter((t) => {
        if (t.kind === kind) {
          t.stop();
          return false;
        }
        return t.readyState === "live";
      });
      const nextStream = new MediaStream([...keptTracks, newTrack]);
      localStreamRef.current = nextStream;
      setLocalStream(nextStream);
      setDeviceWarning(null);

      // Camera sender stays independent from screenSender so user can toggle camera mid-screen-share
      for (const [peerId, pc] of peerConnectionsRef.current.entries()) {
        await attachTrackToPeerAndRenegotiate(peerId, pc, kind, newTrack, nextStream);
      }

      return true;
    },
    [attachTrackToPeerAndRenegotiate]
  );

  const toggleMediaTrack = useCallback(
    async (kind: "audio" | "video") => {
      const isAudio = kind === "audio";
      const currentTracks = isAudio
        ? localStreamRef.current?.getAudioTracks() ?? []
        : localStreamRef.current?.getVideoTracks() ?? [];
      const liveTracks = currentTracks.filter((t) => t.readyState === "live");
      const next = isAudio ? !micOnRef.current : !camOnRef.current;

      const applyState = (enabled: boolean) => {
        if (isAudio) {
          micOnRef.current = enabled;
          setMicOn(enabled);
          syncMediaState(enabled, camOnRef.current, screenSharingRef.current);
        } else {
          camOnRef.current = enabled;
          setCamOn(enabled);
          syncMediaState(micOnRef.current, enabled, screenSharingRef.current);
        }
      };

      if (!next) {
        liveTracks.forEach((t) => {
          t.enabled = false;
        });
        applyState(false);
        return;
      }

      if (liveTracks.length > 0) {
        liveTracks.forEach((t) => {
          t.enabled = true;
        });
        applyState(true);
        return;
      }

      const acquired = await acquireAndAttachTrack(kind);
      if (acquired) {
        applyState(true);
      }
    },
    [acquireAndAttachTrack, syncMediaState]
  );

  const toggleMic = useCallback(() => toggleMediaTrack("audio"), [toggleMediaTrack]);

  const toggleCam = useCallback(() => toggleMediaTrack("video"), [toggleMediaTrack]);

  const toggleScreenShare = useCallback(async () => {
    if (screenSharingRef.current) {
      await stopScreenTrackOnly();
      return;
    }
    try {
      const displayStream = await navigator.mediaDevices.getDisplayMedia({
        video: true,
        audio: false,
      });
      const screenTrack = displayStream.getVideoTracks()[0];
      if (!screenTrack) return;

      screenStreamRef.current = displayStream;
      setScreenStream(displayStream);
      screenSharingRef.current = true;
      setScreenSharing(true);
      syncMediaState(micOnRef.current, camOnRef.current, true, displayStream.id);

      for (const [peerId, pc] of peerConnectionsRef.current.entries()) {
        if (pc.signalingState === "closed") continue;
        const prevScreenSender = screenSendersRef.current.get(peerId);
        if (prevScreenSender) {
          await prevScreenSender.replaceTrack(screenTrack);
        } else {
          const sender = pc.addTrack(screenTrack, displayStream);
          screenSendersRef.current.set(peerId, sender);
          await requestPeerRenegotiation(peerId, pc);
        }
      }

      screenTrack.onended = () => {
        void stopScreenTrackOnly();
      };
    } catch {
      // User cancelled screen picker
    }
  }, [requestPeerRenegotiation, stopScreenTrackOnly, syncMediaState]);

  const admitParticipant = useCallback(
    (targetPeerId: string) => {
      sendSignal({ type: "ADMIT_PARTICIPANT", targetPeerId });
    },
    [sendSignal]
  );

  const admitAll = useCallback(() => {
    sendSignal({ type: "ADMIT_PARTICIPANT", targetAll: true });
  }, [sendSignal]);

  const rejectParticipant = useCallback(
    (targetPeerId: string, reason?: string) => {
      sendSignal({ type: "REJECT_PARTICIPANT", targetPeerId, reason });
    },
    [sendSignal]
  );

  const moveToWaiting = useCallback(
    (targetPeerId: string) => {
      sendSignal({ type: "MOVE_TO_WAITING", targetPeerId });
    },
    [sendSignal]
  );

  const sendChatMessage = useCallback(
    (content: string) => {
      const trimmed = content.trim();
      if (!trimmed) return;
      sendSignal({ type: "CHAT_MESSAGE", content: trimmed });
    },
    [sendSignal]
  );

  const sendRecordingState = useCallback(
    (recordingActive: boolean) => {
      setRoomRecordingActive(recordingActive);
      sendSignal({ type: "RECORDING_STATE", recordingActive });
    },
    [sendSignal]
  );

  const leaveRoom = useCallback(() => {
    intentionalCloseRef.current = true;
    clearReconnectTimer();
    wsReconnectAttemptsRef.current = 0;
    epochRef.current += 1;
    initPromiseRef.current = null;
    closeAllPeerConnections();
    if (wsRef.current) {
      wsRef.current.close();
      wsRef.current = null;
    }
    if (screenStreamRef.current) {
      screenStreamRef.current.getTracks().forEach((t) => t.stop());
      screenStreamRef.current = null;
      setScreenStream(null);
    }
    if (localStreamRef.current) {
      localStreamRef.current.getTracks().forEach((t) => t.stop());
      localStreamRef.current = null;
      setLocalStream(null);
    }
    screenSharingRef.current = false;
    setScreenSharing(false);
  }, [clearReconnectTimer, closeAllPeerConnections]);

  const endRoomForAll = useCallback(() => {
    sendSignal({ type: "END_ROOM" });
    leaveRoom();
    setRoomPhase("ended");
  }, [leaveRoom, sendSignal]);

  useEffect(() => {
    return () => {
      leaveRoom();
    };
  }, [leaveRoom]);

  return {
    roomPhase,
    statusReason,
    selfPeerId,
    micOn,
    camOn,
    screenSharing,
    deviceWarning,
    localStream,
    screenStream,
    remotePeers: Object.values(remotePeers),
    participatedPeers,
    waitingPeers,
    chatMessages,
    roomRecordingActive,
    initPreviewDevices,
    joinRoom,
    toggleMic,
    toggleCam,
    toggleScreenShare,
    admitParticipant,
    admitAll,
    rejectParticipant,
    moveToWaiting,
    sendChatMessage,
    sendRecordingState,
    leaveRoom,
    endRoomForAll,
  };
}
