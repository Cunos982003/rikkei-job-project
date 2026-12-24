import { useEffect, useRef } from "react";
import { Mic, MicOff, MonitorUp, Pin, PinOff, User } from "lucide-react";

interface VideoTileProps {
  stream: MediaStream | null;
  displayName: string;
  roleLabel?: string;
  micOn: boolean;
  camOn: boolean;
  screenSharing?: boolean;
  muted?: boolean;
  mirrored?: boolean;
  isPinned?: boolean;
  isSpeaking?: boolean;
  compact?: boolean;
  onTogglePin?: () => void;
  className?: string;
}

export function VideoTile({
  stream,
  displayName,
  roleLabel,
  micOn,
  camOn,
  screenSharing = false,
  muted = false,
  mirrored = false,
  isPinned = false,
  isSpeaking = false,
  compact = false,
  onTogglePin,
  className = "",
}: VideoTileProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);

  useEffect(() => {
    const el = videoRef.current;
    if (!el) return;
    if (el.srcObject !== stream) {
      el.srcObject = stream;
    }
    if (stream) {
      void el.play().catch(() => {});
    }
  }, [stream, camOn, screenSharing]);

  const showVideo = Boolean(stream) && (camOn || screenSharing);

  return (
    <div
      className={`group relative overflow-hidden rounded-2xl border bg-[#18191e] flex items-center justify-center transition-shadow ${
        isSpeaking ? "border-emerald-400/70 ring-2 ring-emerald-400/70" : "border-white/10"
      } ${className}`}
    >
      <video
        ref={videoRef}
        autoPlay
        playsInline
        muted={muted}
        className={`h-full w-full ${screenSharing ? "object-contain bg-black" : "object-cover"} ${
          mirrored && !screenSharing ? "-scale-x-100" : ""
        } ${showVideo ? "opacity-100" : "opacity-0 pointer-events-none absolute inset-0"}`}
      />

      {!showVideo && (
        <div className={`flex flex-col items-center justify-center text-center ${compact ? "gap-1.5 p-2" : "gap-3 p-4"}`}>
          <div
            className={`flex items-center justify-center rounded-full bg-white/10 text-white/80 ring-1 ring-white/15 ${
              compact ? "h-10 w-10" : "h-16 w-16"
            }`}
          >
            <User className={compact ? "h-5 w-5" : "h-8 w-8"} />
          </div>
          {!compact && <p className="text-xs text-white/50">Camera đang tắt</p>}
        </div>
      )}

      {onTogglePin && (
        <button
          type="button"
          onClick={onTogglePin}
          title={isPinned ? "Bỏ ghim" : "Ghim khung hình"}
          className={`absolute rounded-lg bg-black/60 text-white/80 opacity-0 backdrop-blur transition hover:bg-black/80 hover:text-white group-hover:opacity-100 ${
            compact ? "right-2 top-2 p-1" : "right-3 top-3 p-1.5"
          }`}
        >
          {isPinned ? <PinOff className={compact ? "h-3.5 w-3.5" : "h-4 w-4"} /> : <Pin className={compact ? "h-3.5 w-3.5" : "h-4 w-4"} />}
        </button>
      )}

      <div
        className={`absolute flex items-center justify-between gap-1.5 ${
          compact ? "bottom-2 left-2 right-2" : "bottom-3 left-3 right-3 gap-2"
        }`}
      >
        <div
          className={`flex min-w-0 items-center gap-1.5 rounded-lg bg-black/70 text-white backdrop-blur ${
            compact ? "px-2 py-0.5 text-[11px]" : "px-2.5 py-1 text-xs gap-2"
          }`}
        >
          <span className="truncate font-medium">{displayName}</span>
          {roleLabel && (
            <span className="shrink-0 rounded bg-[#f05123]/25 px-1.5 py-0.5 text-[10px] font-semibold text-[#ff8f6b]">
              {roleLabel}
            </span>
          )}
          {screenSharing && !compact && (
            <span className="inline-flex shrink-0 items-center gap-1 rounded bg-emerald-500/20 px-1.5 py-0.5 text-[10px] font-medium text-emerald-300">
              <MonitorUp className="h-3 w-3" />
              Đang chia sẻ
            </span>
          )}
        </div>

        <div
          className={`flex shrink-0 items-center justify-center rounded-full backdrop-blur ${
            compact ? "h-6 w-6" : "h-7 w-7"
          } ${micOn ? "bg-black/60 text-emerald-400" : "bg-red-500/85 text-white"}`}
          title={micOn ? "Micro đang bật" : "Micro đang tắt"}
        >
          {micOn ? <Mic className={compact ? "h-3 w-3" : "h-3.5 w-3.5"} /> : <MicOff className={compact ? "h-3 w-3" : "h-3.5 w-3.5"} />}
        </div>
      </div>
    </div>
  );
}
