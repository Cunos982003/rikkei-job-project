import { useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  BadgeDollarSign,
  Building2,
  ExternalLink,
  Layers,
  Loader2,
  MessageCircle,
  Search,
  UserCheck,
  Users,
} from "lucide-react";
import { toast } from "sonner";
import {
  internalProposalsApi,
  type ProposalResponse,
} from "../../api/endpoints/internalProposals.api";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import { Button } from "../../components/common/Button";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import { formatSalaryVND } from "../../utils/jobLabels";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

type ChatRole = "HR" | "MENTOR" | "STAFF" | "ADMIN";

function resolveChatRole(rawRole?: string | null): ChatRole {
  const norm = normalizeRole(rawRole ?? undefined);
  if (norm === "HR" || norm === "MENTOR" || norm === "STAFF" || norm === "ADMIN") {
    return norm;
  }
  return "STAFF";
}

function getLatestTimestamp(p: ProposalResponse): string {
  const lastMsg = p.messages.length > 0 ? p.messages[p.messages.length - 1] : null;
  return lastMsg?.createdAt || p.updatedAt || p.createdAt;
}

function formatZaloTime(iso?: string | null): string {
  if (!iso) return "";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return "";
  const now = new Date();
  const sameDay =
    date.getDate() === now.getDate() &&
    date.getMonth() === now.getMonth() &&
    date.getFullYear() === now.getFullYear();
  if (sameDay) {
    return date.toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" });
  }
  return date.toLocaleDateString("vi-VN", { day: "2-digit", month: "2-digit" });
}

function getStatusPill(p: ProposalResponse): { label: string; className: string } {
  if (p.status === "ACCEPTED" || p.createdJobStatus === "APPROVED") {
    return { label: "Đã kích hoạt", className: "bg-emerald-50 text-emerald-700 border-emerald-200" };
  }
  if (p.status === "REJECTED" || p.status === "CANCELLED") {
    return { label: "Đã đóng", className: "bg-rose-50 text-rose-700 border-rose-200" };
  }
  if (p.status === "IN_DISCUSSION") {
    return { label: "Đang trao đổi", className: "bg-sky-50 text-sky-700 border-sky-200" };
  }
  return { label: "Chờ xử lý", className: "bg-amber-50 text-amber-800 border-amber-200" };
}

function getOriginText(p: ProposalResponse): string {
  if (p.createdByRole === "STAFF") return "Staff → HR";
  if (p.createdByRole === "HR") return "HR → Staff";
  return "Mentor ↔ HR";
}

function readSeenCounts(storageKey: string): Record<string, number> {
  try {
    const raw = localStorage.getItem(storageKey);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch {
    return {};
  }
}

export function InternalDiscussionsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();
  const user = useAuthStore((s) => s.user);
  const currentRole = resolveChatRole(user?.role);

  const storageKey = `rikkei-internal-discussions-seen:${user?.id || currentRole}`;
  const [seenState, setSeenState] = useState<{ key: string; counts: Record<string, number> }>(() => ({
    key: storageKey,
    counts: readSeenCounts(storageKey),
  }));
  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [searchQuery, setSearchQuery] = useState<string>("");
  const [mobileShowThread, setMobileShowThread] = useState<boolean>(() => Boolean(searchParams.get("proposalId")));

  const paramProposalId = searchParams.get("proposalId");
  const [manualSelectedId, setManualSelectedId] = useState<string | null>(paramProposalId);

  const { data: threads = [], isLoading } = useQuery({
    queryKey: ["internal-discussions-list", statusFilter],
    queryFn: async () => (await internalProposalsApi.listMyDiscussions(statusFilter)).data ?? [],
    refetchInterval: 3_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });

  const filteredThreads = useMemo(() => {
    const kw = searchQuery.trim().toLowerCase();
    const list = !kw
      ? threads
      : threads.filter((p) =>
          [
            p.title,
            p.companyName,
            p.position,
            p.iocBatchId,
            p.mentorName,
            p.mentorEmail,
            p.targetHrName,
            p.targetHrEmail,
            p.createdByName,
          ]
            .filter(Boolean)
            .some((v) => String(v).toLowerCase().includes(kw))
        );
    return list;
  }, [threads, searchQuery]);

  const selectedId = useMemo(() => {
    if (manualSelectedId && threads.some((t) => t.id === manualSelectedId)) {
      return manualSelectedId;
    }
    if (paramProposalId && threads.some((t) => t.id === paramProposalId)) {
      return paramProposalId;
    }
    return filteredThreads[0]?.id ?? null;
  }, [manualSelectedId, paramProposalId, threads, filteredThreads]);

  const setSelectedId = (id: string | null) => {
    setManualSelectedId(id);
    if (id) {
      const target = threads.find((t) => t.id === id);
      if (target) {
        setSeenState((prev) => {
          const base = prev.key === storageKey ? prev.counts : readSeenCounts(storageKey);
          const next = { ...base, [id]: Math.max(base[id] ?? 0, target.messages.length) };
          return { key: storageKey, counts: next };
        });
      }
    }
  };

  const { data: liveSelectedDetail, isFetching: isDetailFetching } = useQuery({
    queryKey: ["internal-proposal-detail", selectedId],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(selectedId!)).data ?? null,
    enabled: Boolean(selectedId),
    refetchInterval: 2_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });

  const selectedProposal: ProposalResponse | null =
    liveSelectedDetail ??
    (selectedId ? threads.find((t) => t.id === selectedId) ?? null : null);

  const seenCounts = useMemo(() => {
    const base = seenState.key === storageKey ? seenState.counts : readSeenCounts(storageKey);
    if (!selectedProposal) return base;
    const msgLen = selectedProposal.messages.length;
    if ((base[selectedProposal.id] ?? -1) >= msgLen) return base;
    return { ...base, [selectedProposal.id]: msgLen };
  }, [seenState, storageKey, selectedProposal]);

  // Persist seen counts to localStorage when updated
  useEffect(() => {
    try {
      localStorage.setItem(storageKey, JSON.stringify(seenCounts));
    } catch {
      // Ignore storage quota errors
    }
  }, [storageKey, seenCounts]);

  const sendMutation = useMutation({
    mutationFn: ({ id, content }: { id: string; content: string }) =>
      internalProposalsApi.postMessage(id, content),
    onSuccess: (res) => {
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["internal-discussions-list"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi tin nhắn trao đổi"));
      }
    },
  });

  const handleSelectThread = (id: string) => {
    setSelectedId(id);
    setMobileShowThread(true);
    setSearchParams({ proposalId: id }, { replace: true });
  };

  const getJdTargetUrl = (p: ProposalResponse): string => {
    if (currentRole === "HR") {
      return p.createdJobId ? `/hr/jobs/${p.createdJobId}/edit` : "/hr/internal-proposals";
    }
    if (currentRole === "MENTOR") {
      return "/mentor/internal-proposals";
    }
    return p.createdJobId ? `/staff/jobs/${p.createdJobId}` : "/staff/internal-proposals";
  };

  const totalUnread = useMemo(() => {
    return threads.reduce((acc, p) => {
      const seen = seenCounts[p.id];
      if (seen === undefined) return acc;
      const last = p.messages[p.messages.length - 1];
      const isFromSelf =
        Boolean(last) &&
        (user?.id && last.senderId
          ? last.senderId === user.id
          : normalizeRole(last.senderRole) === currentRole);
      if (p.messages.length > seen && last && !isFromSelf) {
        return acc + (p.messages.length - seen);
      }
      return acc;
    }, 0);
  }, [threads, seenCounts, currentRole, user]);

  return (
    <div className="w-full space-y-4">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold text-foreground flex items-center gap-2.5">
            <span className="h-9 w-9 rounded-xl bg-[#0068FF] text-white flex items-center justify-center shadow-sm">
              <MessageCircle className="h-5 w-5" />
            </span>
            Kênh Trao Đổi JD Nội Bộ
            {totalUnread > 0 && (
              <span className="px-2 py-0.5 rounded-full text-xs font-bold bg-rose-500 text-white">
                {totalUnread} mới
              </span>
            )}
          </h1>
          <p className="mt-0.5 text-xs sm:text-sm text-muted">
            Danh sách các JD thực tập nội bộ bạn đang tham gia trao đổi giữa HR, Staff và Mentor (cập nhật thời gian thực).
          </p>
        </div>
      </div>

      {/* Zalo Web Two-Column Workspace */}
      <div className="rounded-2xl border border-border bg-surface shadow-sm overflow-hidden grid grid-cols-1 md:grid-cols-12 min-h-[620px] max-h-[78vh]">
        {/* Left Sidebar: Conversations */}
        <aside
          className={cn(
            "md:col-span-4 lg:col-span-4 border-r border-border flex flex-col bg-background/60 min-h-0",
            mobileShowThread ? "hidden md:flex" : "flex"
          )}
        >
          <div className="p-3 border-b border-border bg-surface space-y-2.5">
            <div className="relative">
              <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Tìm tên JD, công ty, Mentor, HR..."
                className="w-full pl-9 pr-3 py-2 text-xs rounded-xl border border-border bg-background/60 focus:bg-surface focus:outline-none focus:ring-2 focus:ring-[#0068FF]/20 focus:border-[#0068FF]"
              />
            </div>

            <div className="flex flex-wrap gap-1">
              {[
                { value: "ALL", label: "Tất cả" },
                { value: "IN_DISCUSSION", label: "Đang chat" },
                { value: "PENDING", label: "Chờ xử lý" },
                { value: "ACCEPTED", label: "Đã duyệt" },
              ].map((chip) => (
                <button
                  key={chip.value}
                  type="button"
                  onClick={() => setStatusFilter(chip.value)}
                  className={cn(
                    "px-2.5 py-1 rounded-full text-[11px] font-semibold transition-colors cursor-pointer",
                    statusFilter === chip.value
                      ? "bg-[#0068FF] text-white"
                      : "bg-slate-100 text-muted hover:bg-slate-200"
                  )}
                >
                  {chip.label}
                </button>
              ))}
            </div>
          </div>

          <div className="flex-1 overflow-y-auto divide-y divide-slate-100">
            {isLoading ? (
              <div className="p-8 text-center text-xs text-muted flex items-center justify-center gap-2">
                <Loader2 className="h-4 w-4 animate-spin" />
                Đang tải danh sách cuộc trò chuyện...
              </div>
            ) : filteredThreads.length === 0 ? (
              <div className="p-8 text-center space-y-2">
                <Layers className="h-8 w-8 text-slate-300 mx-auto" />
                <p className="text-xs font-semibold text-foreground/90">Chưa có cuộc trao đổi JD nào</p>
                <p className="text-[11px] text-muted">
                  Các JD nội bộ bạn tạo, được gửi tới hoặc đang tham gia thảo luận sẽ tự động hiển thị tại đây.
                </p>
              </div>
            ) : (
              filteredThreads.map((thread) => {
                const isActive = thread.id === selectedId;
                const lastMsg =
                  thread.messages.length > 0 ? thread.messages[thread.messages.length - 1] : null;
                const seen = seenCounts[thread.id];
                const isLastFromSelf =
                  lastMsg !== null &&
                  (user?.id && lastMsg.senderId
                    ? lastMsg.senderId === user.id
                    : normalizeRole(lastMsg.senderRole) === currentRole);
                const unreadCount =
                  seen !== undefined &&
                  thread.messages.length > seen &&
                  lastMsg &&
                  !isLastFromSelf
                    ? thread.messages.length - seen
                    : 0;
                const statusPill = getStatusPill(thread);
                const latestIso = getLatestTimestamp(thread);
                const initial = (thread.companyName || thread.title || "J").trim().charAt(0).toUpperCase();
                const otherOnlineParticipants = (thread.participants ?? []).filter(
                  (pt) => pt.online && (!user?.id || pt.userId !== user.id)
                );
                const hasOnlineOther = otherOnlineParticipants.length > 0;

                return (
                  <button
                    key={thread.id}
                    type="button"
                    onClick={() => handleSelectThread(thread.id)}
                    className={cn(
                      "w-full text-left px-3.5 py-3 flex items-start gap-3 transition-colors cursor-pointer",
                      isActive ? "bg-[#E5F0FF]" : "hover:bg-surface bg-transparent"
                    )}
                  >
                    <div className="relative shrink-0">
                      <div
                        className={cn(
                          "h-11 w-11 rounded-full flex items-center justify-center font-bold text-sm shadow-xs",
                          isActive
                            ? "bg-[#0068FF] text-white"
                            : "bg-gradient-to-br from-sky-500 to-indigo-600 text-white"
                        )}
                      >
                        {initial}
                      </div>
                      {hasOnlineOther && (
                        <span
                          title={otherOnlineParticipants.map((p) => p.name || p.role).join(", ")}
                          className="absolute bottom-0 right-0 h-3 w-3 rounded-full bg-emerald-500 border-2 border-white shadow-[0_0_6px_rgba(16,185,129,0.9)]"
                        />
                      )}
                    </div>

                    <div className="flex-1 min-w-0 space-y-1">
                      <div className="flex items-center justify-between gap-2">
                        <p className={cn("text-sm truncate", unreadCount > 0 ? "font-bold text-foreground" : "font-semibold text-foreground")}>
                          {thread.title}
                        </p>
                        <span className="text-[11px] text-slate-400 shrink-0">
                          {formatZaloTime(latestIso)}
                        </span>
                      </div>

                      <div className="flex items-center gap-1.5 text-[11px] text-muted truncate">
                        <span className="font-medium text-foreground/90 truncate">{thread.companyName}</span>
                        <span>•</span>
                        <span className="text-[#0068FF] font-medium shrink-0">{getOriginText(thread)}</span>
                        {thread.iocBatchId && (
                          <>
                            <span>•</span>
                            <span className="shrink-0">Đợt {thread.iocBatchId}</span>
                          </>
                        )}
                      </div>

                      <div className="flex items-center justify-between gap-2">
                        <p
                          className={cn(
                            "text-xs truncate",
                            unreadCount > 0 ? "font-semibold text-foreground" : "text-muted"
                          )}
                        >
                          {lastMsg
                            ? `${lastMsg.senderName || lastMsg.senderRole}: ${lastMsg.content}`
                            : thread.message || "Bắt đầu trao đổi về JD nội bộ này"}
                        </p>
                        <div className="flex items-center gap-1 shrink-0">
                          <span className={cn("px-1.5 py-0.5 rounded text-[10px] font-semibold border", statusPill.className)}>
                            {statusPill.label}
                          </span>
                          {unreadCount > 0 && (
                            <span className="h-5 min-w-5 px-1.5 rounded-full bg-rose-500 text-white text-[10px] font-bold flex items-center justify-center">
                              {unreadCount}
                            </span>
                          )}
                        </div>
                      </div>
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </aside>

        {/* Right Main Area: Active Zalo Chat */}
        <section
          className={cn(
            "md:col-span-8 lg:col-span-8 flex flex-col min-h-0 bg-surface",
            mobileShowThread ? "flex" : "hidden md:flex"
          )}
        >
          {!selectedProposal ? (
            <div className="flex-1 flex flex-col items-center justify-center p-8 text-center space-y-3 bg-background/60">
              <div className="h-16 w-16 rounded-2xl bg-[#E5F0FF] text-[#0068FF] flex items-center justify-center">
                <MessageCircle className="h-8 w-8" />
              </div>
              <h2 className="text-base font-bold text-foreground">Chọn một JD để bắt đầu trao đổi</h2>
              <p className="text-xs text-muted max-w-sm">
                Mọi tin nhắn trao đổi với HR, Staff và Mentor được đồng bộ tức thì theo từng JD nội bộ.
              </p>
            </div>
          ) : (
            <div className="flex-1 flex flex-col min-h-0 p-3 sm:p-4 space-y-3">
              {/* Compact JD Conversation Header */}
              <div className="rounded-xl border border-border bg-background/60 px-3.5 py-2.5 flex flex-col gap-2">
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-start gap-2 min-w-0">
                    <button
                      type="button"
                      onClick={() => setMobileShowThread(false)}
                      className="md:hidden mt-0.5 p-1 rounded-lg hover:bg-slate-200 text-foreground/90"
                      title="Quay lại danh sách"
                    >
                      <ArrowLeft className="h-4 w-4" />
                    </button>
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="text-sm sm:text-base font-bold text-foreground truncate">
                          {selectedProposal.title}
                        </h2>
                        <span
                          className={cn(
                            "px-2 py-0.5 rounded-full text-[11px] font-semibold border",
                            getStatusPill(selectedProposal).className
                          )}
                        >
                          {getStatusPill(selectedProposal).label}
                        </span>
                        {selectedProposal.iocBatchId && (
                          <span className="px-2 py-0.5 rounded-full text-[11px] font-medium bg-indigo-50 text-indigo-700 border border-indigo-200">
                            Đợt {selectedProposal.iocBatchId}
                          </span>
                        )}
                      </div>
                      <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-muted">
                        <span className="inline-flex items-center gap-1">
                          <Building2 className="h-3.5 w-3.5 text-sky-600" />
                          <strong className="text-foreground">{selectedProposal.companyName}</strong>
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                          Mentor: <strong className="text-foreground">{selectedProposal.mentorName || selectedProposal.mentorEmail}</strong>
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <Users className="h-3.5 w-3.5 text-slate-400" />
                          {selectedProposal.candidates.length} học viên
                        </span>
                        <span className="inline-flex items-center gap-1 text-emerald-700 font-semibold">
                          <BadgeDollarSign className="h-3.5 w-3.5 text-emerald-600" />
                          {formatSalaryVND(selectedProposal.salaryMin, selectedProposal.salaryMax)}
                        </span>
                      </div>
                    </div>
                  </div>

                  <Button
                    variant="outline"
                    size="sm"
                    leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                    onClick={() => navigate(getJdTargetUrl(selectedProposal))}
                    className="shrink-0"
                  >
                    Xem JD
                  </Button>
                </div>
              </div>

              {/* Zalo Chat Panel */}
              <div className="flex-1 min-h-0 overflow-y-auto">
                <ProposalChatPanel
                  messages={selectedProposal.messages}
                  participants={selectedProposal.participants}
                  currentRole={currentRole}
                  currentUserId={user?.id}
                  title={`Trao đổi: ${selectedProposal.title}`}
                  canSend={
                    selectedProposal.status !== "REJECTED" &&
                    selectedProposal.status !== "CANCELLED" &&
                    selectedProposal.createdJobStatus !== "CLOSED"
                  }
                  isSending={sendMutation.isPending}
                  isLiveSyncing={isDetailFetching}
                  placeholder={
                    selectedProposal.createdJobStatus === "CLOSED"
                      ? "JD nội bộ đã đóng — cuộc trao đổi ở chế độ chỉ đọc."
                      : "Nhập nội dung trao đổi (Enter để gửi, Shift+Enter xuống dòng)..."
                  }
                  onSend={(content) =>
                    sendMutation.mutate({ id: selectedProposal.id, content })
                  }
                />
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

export default InternalDiscussionsPage;
