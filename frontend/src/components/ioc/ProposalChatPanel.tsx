import { useEffect, useRef, useState } from "react";
import { ArrowDown, Send } from "lucide-react";
import type { ProposalMessageDto } from "../../api/endpoints/internalProposals.api";
import { Button } from "../common/Button";
import { cn } from "../../utils/cn";

export interface ProposalChatPanelProps {
  messages: ProposalMessageDto[];
  currentRole: "HR" | "MENTOR" | "STAFF" | "ADMIN";
  title?: string;
  canSend: boolean;
  isSending: boolean;
  isLiveSyncing?: boolean;
  placeholder: string;
  onSend: (content: string) => void;
}

function getRoleDisplayLabel(role: string): string {
  switch (role?.toUpperCase()) {
    case "STAFF":
      return "Cán bộ vận hành (Staff)";
    case "ADMIN":
      return "Quản trị viên";
    case "HR":
      return "HR doanh nghiệp";
    case "MENTOR":
      return "Mentor";
    default:
      return role || "Thành viên";
  }
}

export function ProposalChatPanel({
  messages,
  currentRole,
  title = "Trao đổi Mentor ↔ HR",
  canSend,
  isSending,
  isLiveSyncing = false,
  placeholder,
  onSend,
}: ProposalChatPanelProps) {
  const [draft, setDraft] = useState("");
  const [hasUnreadBelow, setHasUnreadBelow] = useState(false);
  const scrollContainerRef = useRef<HTMLDivElement | null>(null);
  const prevCountRef = useRef<number>(messages.length);
  const isNearBottomRef = useRef<boolean>(true);

  const scrollToBottom = (smooth = true) => {
    const el = scrollContainerRef.current;
    if (!el) return;
    el.scrollTo({ top: el.scrollHeight, behavior: smooth ? "smooth" : "auto" });
    setHasUnreadBelow(false);
    isNearBottomRef.current = true;
  };

  useEffect(() => {
    scrollToBottom(false);
  }, []);

  useEffect(() => {
    const prevCount = prevCountRef.current;
    prevCountRef.current = messages.length;
    if (messages.length <= prevCount) return;

    const latest = messages[messages.length - 1];
    const isOwn = latest?.senderRole === currentRole;
    if (isOwn || isNearBottomRef.current) {
      scrollToBottom(true);
    } else {
      setHasUnreadBelow(true);
    }
  }, [messages, currentRole]);

  const handleScroll = () => {
    const el = scrollContainerRef.current;
    if (!el) return;
    const distanceFromBottom = el.scrollHeight - el.scrollTop - el.clientHeight;
    const nearBottom = distanceFromBottom <= 100;
    isNearBottomRef.current = nearBottom;
    if (nearBottom) {
      setHasUnreadBelow(false);
    }
  };

  const handleSubmit = () => {
    const trimmed = draft.trim();
    if (!trimmed || !canSend || isSending) return;
    setDraft("");
    onSend(trimmed);
  };

  return (
    <div className="space-y-2.5">
      <div className="flex items-center justify-between gap-2">
        <span className="text-xs font-bold uppercase tracking-wider text-slate-500">
          {title} ({messages.length})
        </span>
        <span className="inline-flex items-center gap-1.5 text-[11px] font-medium text-emerald-700">
          <span
            className={cn(
              "h-2 w-2 rounded-full bg-emerald-500",
              isLiveSyncing && "animate-pulse"
            )}
          />
          Đang tự động cập nhật
        </span>
      </div>

      <div className="relative">
        <div
          ref={scrollContainerRef}
          onScroll={handleScroll}
          className="space-y-2.5 max-h-72 min-h-[160px] overflow-y-auto rounded-xl border border-slate-200 bg-slate-50/80 p-3"
        >
          {messages.length === 0 ? (
            <p className="text-xs text-slate-400 text-center py-8">
              Chưa có tin nhắn trao đổi nào. Hãy nhắn tin để bắt đầu thảo luận.
            </p>
          ) : (
            messages.map((m) => {
              const normalizedSenderRole = (m.senderRole || "").toUpperCase();
              const isOwn =
                normalizedSenderRole === currentRole ||
                (currentRole === "STAFF" && normalizedSenderRole === "ADMIN");
              const isStaffBubble =
                !isOwn && (normalizedSenderRole === "STAFF" || normalizedSenderRole === "ADMIN");
              return (
                <div
                  key={m.id}
                  className={cn("flex flex-col", isOwn ? "items-end" : "items-start")}
                >
                  <div
                    className={cn(
                      "max-w-[85%] rounded-2xl px-3.5 py-2 text-xs shadow-2xs border",
                      isOwn
                        ? "bg-primary text-white border-primary rounded-br-sm"
                        : isStaffBubble
                          ? "bg-amber-50 text-amber-950 border-amber-200 rounded-bl-sm"
                          : "bg-white text-slate-800 border-slate-200 rounded-bl-sm"
                    )}
                  >
                    <div
                      className={cn(
                        "flex items-center justify-between gap-3 mb-1 text-[10px]",
                        isOwn
                          ? "text-white/80"
                          : isStaffBubble
                            ? "text-amber-800"
                            : "text-slate-500"
                      )}
                    >
                      <span className="font-semibold">
                        {m.senderName || getRoleDisplayLabel(normalizedSenderRole)} • {getRoleDisplayLabel(normalizedSenderRole)}
                      </span>
                      <span>{new Date(m.createdAt).toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" })}</span>
                    </div>
                    <p className="whitespace-pre-wrap leading-relaxed">{m.content}</p>
                  </div>
                  <span className="mt-0.5 px-1 text-[10px] text-slate-400">
                    {new Date(m.createdAt).toLocaleDateString("vi-VN")}
                  </span>
                </div>
              );
            })
          )}
        </div>

        {hasUnreadBelow && (
          <button
            type="button"
            onClick={() => scrollToBottom(true)}
            className="absolute bottom-3 left-1/2 -translate-x-1/2 inline-flex items-center gap-1 rounded-full bg-slate-900/90 px-3 py-1 text-[11px] font-semibold text-white shadow-md hover:bg-slate-900 cursor-pointer"
          >
            <ArrowDown className="h-3 w-3" />
            Tin nhắn mới
          </button>
        )}
      </div>

      {canSend && (
        <div className="flex gap-2">
          <input
            type="text"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === "Enter" && !e.shiftKey) {
                e.preventDefault();
                handleSubmit();
              }
            }}
            placeholder={placeholder}
            className="flex-1 h-9 px-3 text-sm rounded-lg border border-slate-200 bg-white outline-none focus:border-primary"
          />
          <Button
            variant="primary"
            size="sm"
            isLoading={isSending}
            disabled={!draft.trim()}
            leftIcon={<Send className="h-3.5 w-3.5" />}
            onClick={handleSubmit}
          >
            Gửi
          </Button>
        </div>
      )}
    </div>
  );
}
