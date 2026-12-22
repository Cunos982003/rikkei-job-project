import { useEffect, useMemo, useRef, useState } from "react";
import { ArrowDown, Check, MessageCircle, Send } from "lucide-react";
import type {
  ProposalMessageDto,
  ProposalParticipantDto,
} from "../../api/endpoints/internalProposals.api";
import { cn } from "../../utils/cn";

export interface ProposalChatPanelProps {
  messages: ProposalMessageDto[];
  participants?: ProposalParticipantDto[];
  currentRole: "HR" | "MENTOR" | "STAFF" | "ADMIN";
  currentUserId?: string | null;
  title?: string;
  canSend: boolean;
  isSending: boolean;
  isLiveSyncing?: boolean;
  placeholder: string;
  onSend: (content: string) => void;
}

const ROLE_META: Record<
  string,
  { shortLabel: string; fullLabel: string; avatarBg: string; badgeClass: string }
> = {
  STAFF: {
    shortLabel: "Staff",
    fullLabel: "Cán bộ vận hành",
    avatarBg: "bg-amber-500 text-white",
    badgeClass: "bg-amber-100 text-amber-800 border-amber-200",
  },
  ADMIN: {
    shortLabel: "Admin",
    fullLabel: "Quản trị viên",
    avatarBg: "bg-rose-600 text-white",
    badgeClass: "bg-rose-100 text-rose-800 border-rose-200",
  },
  HR: {
    shortLabel: "HR",
    fullLabel: "HR doanh nghiệp",
    avatarBg: "bg-sky-600 text-white",
    badgeClass: "bg-sky-100 text-sky-800 border-sky-200",
  },
  MENTOR: {
    shortLabel: "Mentor",
    fullLabel: "Mentor phụ trách",
    avatarBg: "bg-indigo-600 text-white",
    badgeClass: "bg-indigo-100 text-indigo-800 border-indigo-200",
  },
};

const QUICK_REPLIES: Record<"HR" | "MENTOR" | "STAFF" | "ADMIN", string[]> = {
  STAFF: [
    "Vui lòng bổ sung mô tả công việc & phúc lợi",
    "Cần làm rõ mức lương / trợ cấp thực tập",
    "Danh sách ứng viên hợp lệ, mình sẽ duyệt ngay",
  ],
  ADMIN: [
    "Vui lòng bổ sung mô tả công việc & phúc lợi",
    "Đã kiểm tra thông tin JD nội bộ",
  ],
  HR: [
    "Đã cập nhật đầy đủ thông tin JD",
    "Nhờ Staff kiểm tra và phê duyệt giúp JD này",
    "Cảm ơn, bên mình sẽ điều chỉnh ngay",
  ],
  MENTOR: [
    "Đã xác nhận danh sách ứng viên tham gia",
    "Cần trao đổi thêm về đề tài & lịch thực tập IOC",
  ],
};

function getRoleMeta(role?: string) {
  const key = (role || "").toUpperCase();
  return (
    ROLE_META[key] ?? {
      shortLabel: key || "TV",
      fullLabel: role || "Thành viên",
      avatarBg: "bg-slate-600 text-white",
      badgeClass: "bg-slate-100 text-slate-700 border-slate-200",
    }
  );
}

function getInitials(name?: string | null, fallback = "TV"): string {
  if (!name?.trim()) return fallback.slice(0, 2).toUpperCase();
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

function getDateKey(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function formatDateDivider(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  const now = new Date();
  const todayKey = getDateKey(now.toISOString());
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const yesterdayKey = getDateKey(yesterday.toISOString());
  const targetKey = getDateKey(iso);

  if (targetKey === todayKey) return "Hôm nay";
  if (targetKey === yesterdayKey) return "Hôm qua";
  return d.toLocaleDateString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

function formatTime(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return d.toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" });
}

function isOwnProposalMessage(
  msg: ProposalMessageDto | null | undefined,
  currentRole: "HR" | "MENTOR" | "STAFF" | "ADMIN",
  currentUserId?: string | null
): boolean {
  if (!msg) return false;
  if (currentUserId && msg.senderId) {
    return msg.senderId === currentUserId;
  }
  const normalizedSenderRole = (msg.senderRole || "").toUpperCase();
  return normalizedSenderRole === currentRole;
}

export function ProposalChatPanel({
  messages,
  participants = [],
  currentRole,
  currentUserId,
  title = "Trao đổi Mentor ↔ HR",
  canSend,
  isSending,
  placeholder,
  onSend,
}: ProposalChatPanelProps) {
  const [draft, setDraft] = useState("");
  const [hasUnreadBelow, setHasUnreadBelow] = useState(false);
  const scrollContainerRef = useRef<HTMLDivElement | null>(null);
  const textareaRef = useRef<HTMLTextAreaElement | null>(null);
  const prevCountRef = useRef<number>(messages.length);
  const isNearBottomRef = useRef<boolean>(true);

  const scrollToBottom = (smooth = true) => {
    const el = scrollContainerRef.current;
    if (!el) return;
    if (typeof el.scrollTo === "function") {
      el.scrollTo({ top: el.scrollHeight, behavior: smooth ? "smooth" : "auto" });
    } else {
      el.scrollTop = el.scrollHeight;
    }
    setHasUnreadBelow(false);
    isNearBottomRef.current = true;
  };

  useEffect(() => {
    scrollToBottom(false);
  }, []);

  const onlineIdSet = useMemo(() => {
    const set = new Set<string>();
    for (const p of participants) {
      if (p.online && p.userId) set.add(p.userId);
    }
    return set;
  }, [participants]);

  const otherParticipants = useMemo(() => {
    return participants.filter((p) => !currentUserId || p.userId !== currentUserId);
  }, [participants, currentUserId]);

  const onlineOthers = useMemo(
    () => otherParticipants.filter((p) => p.online),
    [otherParticipants]
  );

  useEffect(() => {
    const prevCount = prevCountRef.current;
    prevCountRef.current = messages.length;
    if (messages.length <= prevCount) return;

    const latest = messages[messages.length - 1];
    const isOwn = isOwnProposalMessage(latest, currentRole, currentUserId);
    if (isOwn || isNearBottomRef.current) {
      scrollToBottom(true);
    } else {
      setHasUnreadBelow(true);
    }
  }, [messages, currentRole, currentUserId]);

  // Auto-resize composer textarea like Zalo
  useEffect(() => {
    const ta = textareaRef.current;
    if (!ta) return;
    ta.style.height = "auto";
    ta.style.height = `${Math.min(ta.scrollHeight, 108)}px`;
  }, [draft]);

  const handleScroll = () => {
    const el = scrollContainerRef.current;
    if (!el) return;
    const distanceFromBottom = el.scrollHeight - el.scrollTop - el.clientHeight;
    const nearBottom = distanceFromBottom <= 96;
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

  const handleQuickReply = (text: string) => {
    setDraft(text);
    textareaRef.current?.focus();
  };

  // Precompute date dividers and consecutive sender grouping (Zalo style)
  const decoratedMessages = useMemo(() => {
    return messages.map((m, idx) => {
      const prev = idx > 0 ? messages[idx - 1] : null;
      const next = idx < messages.length - 1 ? messages[idx + 1] : null;

      const curDateKey = getDateKey(m.createdAt);
      const prevDateKey = prev ? getDateKey(prev.createdAt) : null;
      const nextDateKey = next ? getDateKey(next.createdAt) : null;

      const showDateDivider = curDateKey !== prevDateKey;

      const curTime = new Date(m.createdAt).getTime();
      const prevTime = prev ? new Date(prev.createdAt).getTime() : 0;
      const nextTime = next ? new Date(next.createdAt).getTime() : 0;

      const sameAsPrev =
        Boolean(prev) &&
        !showDateDivider &&
        prev!.senderId === m.senderId &&
        (prev!.senderRole || "").toUpperCase() === (m.senderRole || "").toUpperCase() &&
        Math.abs(curTime - prevTime) <= 5 * 60 * 1000;

      const sameAsNext =
        Boolean(next) &&
        curDateKey === nextDateKey &&
        next!.senderId === m.senderId &&
        (next!.senderRole || "").toUpperCase() === (m.senderRole || "").toUpperCase() &&
        Math.abs(nextTime - curTime) <= 5 * 60 * 1000;

      return {
        msg: m,
        showDateDivider,
        isFirstInGroup: !sameAsPrev,
        isLastInGroup: !sameAsNext,
      };
    });
  }, [messages]);

  const quickReplies = QUICK_REPLIES[currentRole] ?? [];

  return (
    <div className="overflow-hidden rounded-2xl border border-slate-200/90 bg-white shadow-xs">
      {/* Zalo-style Chat Header */}
      <div className="border-b border-slate-200 bg-white px-4 py-2.5 space-y-2">
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-sky-100 text-sky-600">
              <MessageCircle className="h-4 w-4" />
            </div>
            <div className="min-w-0">
              <p className="truncate text-sm font-bold text-slate-900">{title}</p>
              <p className="text-[11px] text-slate-500">
                {messages.length > 0 ? `${messages.length} tin nhắn trao đổi` : "Bắt đầu cuộc trò chuyện"}
              </p>
            </div>
          </div>

          <span
            className={cn(
              "inline-flex shrink-0 items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-medium",
              onlineOthers.length > 0
                ? "bg-emerald-50 border-emerald-200/80 text-emerald-700"
                : "bg-slate-50 border-slate-200 text-slate-500"
            )}
          >
            <span
              className={cn(
                "h-2 w-2 rounded-full",
                onlineOthers.length > 0
                  ? "bg-emerald-500 shadow-[0_0_8px_rgba(16,185,129,0.9)] animate-pulse"
                  : "bg-slate-300"
              )}
            />
            {onlineOthers.length > 0
              ? `${onlineOthers.length} thành viên đang online`
              : "Chưa có thành viên khác online"}
          </span>
        </div>

        {otherParticipants.length > 0 && (
          <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
            {otherParticipants.map((p) => {
              const pMeta = getRoleMeta(p.role);
              return (
                <span
                  key={p.userId}
                  title={
                    p.online
                      ? `${p.name || pMeta.fullLabel} (${pMeta.shortLabel}) đang online`
                      : `${p.name || pMeta.fullLabel} (${pMeta.shortLabel}) đang offline`
                  }
                  className={cn(
                    "inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium transition-colors",
                    p.online
                      ? "bg-emerald-50/70 border-emerald-200 text-slate-800"
                      : "bg-slate-50 border-slate-200/80 text-slate-500"
                  )}
                >
                  <span className="truncate max-w-[160px]">{p.name || pMeta.fullLabel}</span>
                  <span
                    className={cn(
                      "rounded px-1 py-0 text-[9px] font-semibold uppercase",
                      pMeta.badgeClass
                    )}
                  >
                    {pMeta.shortLabel}
                  </span>
                  {p.online ? (
                    <span
                      aria-label="Đang online"
                      className="h-2 w-2 shrink-0 rounded-full bg-emerald-500 shadow-[0_0_8px_rgba(16,185,129,0.95)] ring-2 ring-emerald-200"
                    />
                  ) : (
                    <span
                      aria-label="Offline"
                      className="h-1.5 w-1.5 shrink-0 rounded-full bg-slate-300"
                    />
                  )}
                </span>
              );
            })}
          </div>
        )}
      </div>

      {/* Zalo-style Message Canvas */}
      <div className="relative bg-[#e8eff7]">
        <div
          ref={scrollContainerRef}
          onScroll={handleScroll}
          className="max-h-80 min-h-[210px] overflow-y-auto px-3.5 py-3.5 sm:px-4"
        >
          {decoratedMessages.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-10 text-center">
              <div className="mb-2 flex h-11 w-11 items-center justify-center rounded-full bg-white/90 text-sky-500 shadow-2xs">
                <MessageCircle className="h-5 w-5" />
              </div>
              <p className="text-xs font-semibold text-slate-700">Chưa có tin nhắn trao đổi nào</p>
              <p className="mt-0.5 text-[11px] text-slate-500">
                Gửi tin nhắn hoặc chọn gợi ý nhanh bên dưới để bắt đầu thảo luận.
              </p>
            </div>
          ) : (
            decoratedMessages.map(({ msg: m, showDateDivider, isFirstInGroup, isLastInGroup }, index) => {
              const normalizedSenderRole = (m.senderRole || "").toUpperCase();
              const isOwn = isOwnProposalMessage(m, currentRole, currentUserId);
              const isSenderOnline = Boolean(m.senderId && onlineIdSet.has(m.senderId));
              const roleMeta = getRoleMeta(normalizedSenderRole);
              const isStaffIncoming =
                !isOwn && (normalizedSenderRole === "STAFF" || normalizedSenderRole === "ADMIN");
              const isLatestOwn = isOwn && index === decoratedMessages.length - 1;

              return (
                <div key={m.id}>
                  {/* Centered Date Pill Divider */}
                  {showDateDivider && (
                    <div className="my-3 flex items-center justify-center">
                      <span className="rounded-full bg-slate-900/12 px-3 py-0.5 text-[11px] font-medium text-slate-600">
                        {formatDateDivider(m.createdAt)}
                      </span>
                    </div>
                  )}

                  <div
                    className={cn(
                      "flex items-end gap-2",
                      isOwn ? "justify-end" : "justify-start",
                      isFirstInGroup ? "mt-3" : "mt-1"
                    )}
                  >
                    {/* Incoming Avatar (32px, shown on first bubble of group like Zalo) */}
                    {!isOwn && (
                      <div className="w-8 shrink-0 self-start">
                        {isFirstInGroup ? (
                          <div
                            className={cn(
                              "flex h-8 w-8 items-center justify-center rounded-full text-[11px] font-bold shadow-2xs",
                              roleMeta.avatarBg
                            )}
                            title={`${m.senderName || roleMeta.fullLabel} (${roleMeta.fullLabel})`}
                          >
                            {getInitials(m.senderName, roleMeta.shortLabel)}
                          </div>
                        ) : null}
                      </div>
                    )}

                    <div
                      className={cn(
                        "flex max-w-[82%] sm:max-w-[74%] flex-col",
                        isOwn ? "items-end" : "items-start"
                      )}
                    >
                      {/* Sender Name & Role Tag on first message of incoming group */}
                      {!isOwn && isFirstInGroup && (
                        <div className="mb-1 flex items-center gap-1.5 px-1">
                          <span className="text-[11px] font-semibold text-slate-700">
                            {m.senderName || roleMeta.fullLabel}
                          </span>
                          {isSenderOnline && (
                            <span
                              title="Đang online"
                              className="h-2 w-2 shrink-0 rounded-full bg-emerald-500 shadow-[0_0_7px_rgba(16,185,129,0.95)] ring-2 ring-emerald-200/80"
                            />
                          )}
                          <span
                            className={cn(
                              "rounded-full border px-1.5 py-0 text-[10px] font-semibold leading-4",
                              roleMeta.badgeClass
                            )}
                          >
                            {roleMeta.shortLabel}
                          </span>
                        </div>
                      )}

                      {/* Message Bubble (Zalo soft sky-blue for outgoing, crisp white for incoming) */}
                      <div
                        className={cn(
                          "relative px-3.5 py-2 text-[13px] leading-relaxed shadow-2xs transition-colors",
                          isOwn
                            ? cn(
                                "bg-[#dbeafe] text-slate-900 border border-[#bfdbfe]",
                                isFirstInGroup && isLastInGroup
                                  ? "rounded-2xl rounded-br-md"
                                  : isFirstInGroup
                                    ? "rounded-2xl rounded-br-sm"
                                    : isLastInGroup
                                      ? "rounded-2xl rounded-tr-sm rounded-br-md"
                                      : "rounded-2xl rounded-r-sm"
                              )
                            : cn(
                                isStaffIncoming
                                  ? "bg-amber-50/95 text-slate-900 border border-amber-200/90"
                                  : "bg-white text-slate-800 border border-slate-200/80",
                                isFirstInGroup && isLastInGroup
                                  ? "rounded-2xl rounded-bl-md"
                                  : isFirstInGroup
                                    ? "rounded-2xl rounded-bl-sm"
                                    : isLastInGroup
                                      ? "rounded-2xl rounded-tl-sm rounded-bl-md"
                                      : "rounded-2xl rounded-l-sm"
                              )
                        )}
                      >
                        <p className="whitespace-pre-wrap break-words">{m.content}</p>
                        {isLastInGroup && (
                          <div
                            className={cn(
                              "mt-1 flex items-center gap-1 text-[10px]",
                              isOwn ? "justify-end text-sky-800/70" : "justify-start text-slate-400"
                            )}
                          >
                            <span>{formatTime(m.createdAt)}</span>
                            {isLatestOwn && (
                              <span className="inline-flex items-center gap-0.5 font-medium text-sky-700">
                                • <Check className="h-2.5 w-2.5" /> Đã gửi
                              </span>
                            )}
                          </div>
                        )}
                      </div>
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>

        {/* Floating "Tin nhắn mới" pill when scrolled up */}
        {hasUnreadBelow && (
          <button
            type="button"
            onClick={() => scrollToBottom(true)}
            className="absolute bottom-3 left-1/2 -translate-x-1/2 inline-flex items-center gap-1 rounded-full bg-sky-600 px-3 py-1 text-[11px] font-semibold text-white shadow-md hover:bg-sky-700 cursor-pointer"
          >
            <ArrowDown className="h-3 w-3" />
            Tin nhắn mới
          </button>
        )}
      </div>

      {/* Quick Reply Chips + Zalo-style Composer Bar */}
      {canSend && (
        <div className="border-t border-slate-200 bg-white">
          {quickReplies.length > 0 && (
            <div className="flex items-center gap-1.5 overflow-x-auto px-3 pt-2 pb-1">
              {quickReplies.map((chip) => (
                <button
                  key={chip}
                  type="button"
                  onClick={() => handleQuickReply(chip)}
                  className="shrink-0 rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] font-medium text-slate-600 transition-colors hover:border-sky-300 hover:bg-sky-50 hover:text-sky-700 cursor-pointer"
                >
                  {chip}
                </button>
              ))}
            </div>
          )}

          <div className="flex items-end gap-2 px-3 py-2.5">
            <textarea
              ref={textareaRef}
              rows={1}
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && !e.shiftKey) {
                  e.preventDefault();
                  handleSubmit();
                }
              }}
              placeholder={placeholder}
              className="flex-1 resize-none rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2 text-sm text-slate-900 placeholder:text-slate-400 outline-none transition-colors focus:border-sky-500 focus:bg-white focus:ring-2 focus:ring-sky-500/15"
            />
            <button
              type="button"
              disabled={!draft.trim() || isSending}
              onClick={handleSubmit}
              aria-label="Gửi tin nhắn"
              className={cn(
                "inline-flex h-10 shrink-0 items-center justify-center gap-1.5 rounded-xl px-4 text-xs font-semibold transition-all",
                draft.trim() && !isSending
                  ? "bg-sky-600 text-white shadow-xs hover:bg-sky-700 cursor-pointer"
                  : "bg-slate-100 text-slate-400 cursor-not-allowed"
              )}
            >
              <Send className="h-3.5 w-3.5" />
              <span>{isSending ? "Đang gửi..." : "Gửi"}</span>
            </button>
          </div>
          <p className="px-3.5 pb-2 text-[10px] text-slate-400">
            Nhấn <strong>Enter</strong> để gửi • <strong>Shift + Enter</strong> để xuống dòng
          </p>
        </div>
      )}
    </div>
  );
}
