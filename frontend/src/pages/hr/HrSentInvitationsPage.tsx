import { useEffect, useMemo, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  Calendar,
  Plus,
  RefreshCw,
  Search,
  Send,
} from "lucide-react";
import { companiesApi } from "@/api/endpoints/companies.api";
import { hrJobsApi, type JobListItem } from "@/api/endpoints/hrJobs.api";
import {
  interviewsApi,
  type CompanyInterviewInvitationItem,
  type InterviewInvitationStatus,
} from "@/api/endpoints/interviews.api";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import {
  InviteRoundSlotsModal,
  type InviteSlotsActionMode,
} from "@/features/hr-interviews/InviteRoundSlotsModal";
import { QuickScheduleModal } from "@/features/hr-interviews/QuickScheduleModal";
import { SentInvitationCard } from "@/features/hr-interviews/SentInvitationCard";

type InvitationFilter = InterviewInvitationStatus | "ALL";

const INVITATION_FILTER_TABS: { value: InvitationFilter; label: string }[] = [
  { value: "ALL", label: "Tất cả" },
  { value: "PENDING_CANDIDATE", label: "Chờ ứng viên chọn" },
  { value: "EXPIRED", label: "Quá hạn phản hồi" },
  { value: "SCHEDULED", label: "Đã chốt lịch" },
  { value: "DONE", label: "Hoàn thành" },
  { value: "CANCELLED", label: "Đã hủy / Đổi lịch" },
];

export function HrSentInvitationsPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [statusFilter, setStatusFilter] = useState<InvitationFilter>("ALL");
  const [searchTerm, setSearchTerm] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "email_asc">("newest");
  const [isQuickAddOpen, setIsQuickAddOpen] = useState(false);
  const [slotActionState, setSlotActionState] = useState<{
    invitation: CompanyInterviewInvitationItem | null;
    mode: InviteSlotsActionMode;
  }>({ invitation: null, mode: "RESCHEDULE" });
  const [nowMs, setNowMs] = useState(() => Date.now());

  useEffect(() => {
    const timer = window.setInterval(() => {
      setNowMs(Date.now());
    }, 60000);
    return () => window.clearInterval(timer);
  }, []);

  const {
    data: invitationsRes,
    isLoading,
    isError,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: ["companyInterviewInvitations"],
    queryFn: () => interviewsApi.listCompanyInvitations(),
  });

  const { data: companyRes } = useQuery({
    queryKey: ["hrCompanyProfile"],
    queryFn: () => companiesApi.getMyCompany(),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  const { data: myJobsRes } = useQuery({
    queryKey: ["hrCompanyJobsLookup"],
    queryFn: () => hrJobsApi.getMyJobs({ page: 0, size: 200 }),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  const invitations = useMemo(
    () => invitationsRes?.data ?? [],
    [invitationsRes?.data]
  );

  const jobsById = useMemo(() => {
    const map = new Map<string, JobListItem>();
    for (const job of myJobsRes?.data?.items ?? []) {
      map.set(job.id, job);
    }
    return map;
  }, [myJobsRes?.data?.items]);

  const countsByStatus = useMemo(() => {
    const counts: Record<InvitationFilter, number> = {
      ALL: invitations.length,
      PENDING_CANDIDATE: 0,
      EXPIRED: 0,
      SCHEDULED: 0,
      DONE: 0,
      CANCELLED: 0,
    };
    for (const item of invitations) {
      counts[item.invitationStatus] = (counts[item.invitationStatus] ?? 0) + 1;
    }
    return counts;
  }, [invitations]);

  const filteredInvitations = useMemo(() => {
    const normalized = searchTerm.trim().toLowerCase();
    const list = invitations.filter((item) => {
      if (statusFilter !== "ALL" && item.invitationStatus !== statusFilter) {
        return false;
      }
      if (!normalized) return true;
      const jobTitle = jobsById.get(item.jobId)?.title ?? "";
      return (
        (item.candidateEmail ?? "").toLowerCase().includes(normalized) ||
        (item.interviewerEmail ?? "").toLowerCase().includes(normalized) ||
        item.roundName.toLowerCase().includes(normalized) ||
        jobTitle.toLowerCase().includes(normalized)
      );
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.sentAt || 0).getTime() - new Date(b.sentAt || 0).getTime();
      }
      if (sortBy === "email_asc") {
        return (a.candidateEmail || "").localeCompare(b.candidateEmail || "", "vi");
      }
      return new Date(b.sentAt || 0).getTime() - new Date(a.sentAt || 0).getTime();
    });
    return list;
  }, [invitations, statusFilter, searchTerm, jobsById, sortBy]);

  const companyName = companyRes?.data?.name;

  const openApplicationDetail = (recruitmentId: string) => {
    navigate(`/hr/applications/${recruitmentId}`, {
      state: { from: location.pathname + location.search },
    });
  };

  return (
    <div className="space-y-6 pb-12">
      {/* Page Header matching HR standard layout */}
      <div className="border-b border-border pb-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-foreground">
            Lịch phỏng vấn đã gửi
          </h1>
          <p className="mt-1 text-sm text-muted">
            Theo dõi các lời mời &amp; khung giờ phỏng vấn đã gửi tới ứng viên, tình trạng phản hồi và xử lý đổi lịch.
          </p>
        </div>

        <Link
          to="/hr/interviews"
          className="inline-flex items-center gap-1.5 self-start sm:self-auto px-3.5 py-2 rounded-xl border border-border bg-surface hover:border-primary/40 text-xs font-semibold text-foreground transition-colors whitespace-nowrap"
        >
          <Calendar className="h-3.5 w-3.5 text-primary" />
          <span>Xem lịch phỏng vấn tuần</span>
        </Link>
      </div>

      {/* Main Container */}
      <section
        aria-label="Danh sách lịch phỏng vấn đã gửi"
        className="rounded-2xl bg-surface border border-border p-3.5 sm:p-5 space-y-4 text-foreground shadow-sm"
      >
        {/* Top Toolbar: Stats + Search + CTA */}
        <div className="rounded-2xl bg-background border border-border px-3.5 py-2.5 flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3">
          <div className="relative flex-1 max-w-md">
            <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Tìm theo email ứng viên, người phỏng vấn hoặc vị trí..."
              className="w-full rounded-xl bg-surface border border-border pl-9 pr-3 py-2 text-xs sm:text-[13px] text-foreground placeholder:text-muted focus:outline-none focus:border-primary/60"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <select
              aria-label="Sắp xếp lời mời phỏng vấn"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="rounded-xl bg-surface border border-border px-2.5 py-2 text-xs text-foreground outline-none focus:border-primary/60"
            >
              <option value="newest">Mới gửi nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="email_asc">Email ứng viên A → Z</option>
            </select>
            <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-semibold bg-amber-500/10 border border-amber-500/40 text-amber-600 whitespace-nowrap">
              Chờ chọn: {countsByStatus.PENDING_CANDIDATE}
            </span>
            <span className="inline-flex items-center px-3 py-1 rounded-full text-xs font-semibold bg-rose-500/10 border border-rose-500/35 text-rose-600 whitespace-nowrap">
              Quá hạn: {countsByStatus.EXPIRED}
            </span>
            <button
              type="button"
              onClick={() => {
                setNowMs(Date.now());
                void refetch();
              }}
              aria-label="Làm mới danh sách"
              title="Làm mới danh sách"
              className="p-2 rounded-xl bg-surface border border-border text-muted hover:text-foreground hover:border-primary/40 transition-colors cursor-pointer"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`}
              />
            </button>
            <button
              type="button"
              onClick={() => setIsQuickAddOpen(true)}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary hover:bg-primary-hover text-white shadow-sm transition-colors cursor-pointer whitespace-nowrap"
            >
              <Plus className="h-3.5 w-3.5 stroke-[2.5]" />
              Gửi lịch mới
            </button>
          </div>
        </div>

        {/* Status Filter Chips */}
        <div className="flex flex-wrap gap-2">
          {INVITATION_FILTER_TABS.map((tab) => {
            const active = statusFilter === tab.value;
            const count = countsByStatus[tab.value];
            return (
              <button
                key={tab.value}
                type="button"
                onClick={() => setStatusFilter(tab.value)}
                className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium border transition-colors cursor-pointer ${
                  active
                    ? "bg-primary border-primary text-white font-semibold shadow-xs"
                    : "bg-background border-border text-muted hover:border-primary/40 hover:text-foreground"
                }`}
              >
                <span>{tab.label}</span>
                <span
                  className={`px-1.5 py-0.2 rounded-full text-[10px] tabular-nums ${
                    active ? "bg-white/20 text-white" : "bg-surface text-muted border border-border"
                  }`}
                >
                  {count}
                </span>
              </button>
            );
          })}
        </div>

        {/* List Body */}
        {isLoading ? (
          <div className="space-y-3">
            {Array.from({ length: 3 }).map((_, idx) => (
              <Skeleton key={idx} className="h-44 rounded-2xl bg-background" />
            ))}
          </div>
        ) : isError ? (
          <div className="rounded-2xl bg-background border border-border py-12 px-4 text-center space-y-3">
            <p className="text-sm font-medium text-rose-600">
              Không thể tải danh sách lời mời phỏng vấn đã gửi. Vui lòng kiểm tra kết nối dịch vụ tuyển dụng.
            </p>
            <Button
              size="sm"
              variant="outline"
              onClick={() => void refetch()}
            >
              Thử lại
            </Button>
          </div>
        ) : filteredInvitations.length === 0 ? (
          <div className="rounded-2xl bg-background border border-border py-14 px-4 text-center space-y-3">
            <Send className="h-9 w-9 text-muted mx-auto" />
            <div className="space-y-1">
              <h2 className="text-sm font-semibold text-foreground">
                {invitations.length === 0
                  ? "Chưa có lời mời phỏng vấn nào được gửi"
                  : "Không tìm thấy lời mời khớp điều kiện lọc"}
              </h2>
              <p className="text-xs text-muted max-w-md mx-auto">
                {invitations.length === 0
                  ? "Khi bạn gửi đề xuất khung giờ phỏng vấn tới ứng viên, toàn bộ lịch sử và trạng thái phản hồi sẽ hiển thị tại đây."
                  : "Thử thay đổi bộ lọc trạng thái hoặc từ khóa tìm kiếm để xem các lời mời khác."}
              </p>
            </div>
            {invitations.length === 0 && (
              <button
                type="button"
                onClick={() => setIsQuickAddOpen(true)}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary hover:bg-primary-hover text-white shadow-sm transition-colors cursor-pointer whitespace-nowrap"
              >
                <Plus className="h-3.5 w-3.5 stroke-[2.5]" />
                Gửi lời mời phỏng vấn đầu tiên
              </button>
            )}
          </div>
        ) : (
          <div className="space-y-3">
            {filteredInvitations.map((item) => (
              <SentInvitationCard
                key={item.roundId}
                item={item}
                companyName={companyName}
                job={jobsById.get(item.jobId)}
                nowMs={nowMs}
                onOpenApplication={openApplicationDetail}
                onOpenSlotAction={(target, mode) =>
                  setSlotActionState({ invitation: target, mode })
                }
              />
            ))}
          </div>
        )}
      </section>

      {/* Modals */}
      <QuickScheduleModal
        isOpen={isQuickAddOpen}
        jobsById={jobsById}
        onClose={() => setIsQuickAddOpen(false)}
      />

      <InviteRoundSlotsModal
        invitation={slotActionState.invitation}
        mode={slotActionState.mode}
        job={
          slotActionState.invitation
            ? jobsById.get(slotActionState.invitation.jobId)
            : undefined
        }
        onClose={() =>
          setSlotActionState({ invitation: null, mode: "RESCHEDULE" })
        }
      />
    </div>
  );
}
