import React, { useState, useCallback, useMemo, useEffect } from "react";
import { useParams, useNavigate } from "react-router-dom";
import { useQuery, useQueries, useMutation, useQueryClient } from "@tanstack/react-query";
import { Building2, Briefcase, Users, Download, X, Calendar, Clock, Info, Copy, Search, Gift, CheckCircle } from "lucide-react";
import { cn } from "../../utils/cn";
import { Card } from "../../components/ui/card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "../../components/ui/select";
import { Input } from "../../components/common/Input";
import { Textarea } from "../../components/ui/textarea";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "../../components/ui/dialog";
import { createPortal } from "react-dom";
import { KanbanBoard } from "../../components/recruitment/KanbanBoard";
import { BoardSidebar } from "../../components/recruitment/BoardSidebar";
import { SlotDraftListEditor } from "../../features/hr-interviews/SlotDraftListEditor";
import { ResponseDeadlineSelector } from "../../features/hr-interviews/ResponseDeadlineSelector";
import {
  createDefaultSlotDraft,
  resolveResponseDeadlineIso,
  validateAndBuildSlotInputs,
} from "../../features/hr-interviews/interviewCalendarUtils";
import { boardApi } from "../../api/endpoints/board.api";
import { boardKeys } from "../../api/queryKeys";
import { jobCandidatesApi } from "../../api/endpoints/jobCandidates.api";
import { staffCompaniesApi } from "../../api/endpoints/staffCompanies.api";
import { staffJobsApi } from "../../api/endpoints/staffJobs.api";
import { interviewsApi, type InterviewSlotInput, type CompanyInterviewItem } from "../../api/endpoints/interviews.api";
import { InterviewDetailModal } from "../../features/hr-interviews/InterviewDetailModal";
import { getRoundScoreMeta } from "../../features/hr-interviews/roundScoreUtils";
import { recruitmentApi } from "../../api/endpoints/recruitment.api";
import { offersApi } from "../../api/endpoints/offers.api";
import { api } from "../../api/client";
import { useAuthStore } from "../../store/useAuthStore";
import type { BoardCard, BoardResponse, RecruitmentStatus } from "../../api/endpoints/board.api";
import type { InterviewRoundResult, InterviewRoundSummary } from "../../api/endpoints/recruitment.api";
import type { JobSummaryItem } from "../../api/endpoints/jobCandidates.api";
import type { SlotDraft, ResponseDeadlineMode } from "../../features/hr-interviews/interviewCalendarUtils";
import { BOARD_COLUMNS, BOARD_COLUMN_LABELS } from "../../api/endpoints/board.api";
import { localizeErrorMessage } from "../../utils/viErrorMessages";
import { toast } from "sonner";

function toLocalDateTimeInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

const COLUMN_DOT_COLORS: Record<RecruitmentStatus, string> = {
  SUBMITTED: "bg-blue-500",
  SCREENING: "bg-amber-500",
  INTERVIEW: "bg-purple-500",
  OFFER: "bg-emerald-500",
  HIRED: "bg-teal-500",
  REJECTED: "bg-rose-500",
  WITHDRAWN: "bg-slate-400",
};

// DialogWrapper with createPortal for proper z-index layering
// Drawer: z-40, Dialog: z-50, Toast: z-60
function DialogWrapper({
  children,
  className = "max-w-lg max-h-[90vh] overflow-y-auto",
  ...props
}: { children: React.ReactNode; className?: string } & React.ComponentPropsWithoutRef<typeof DialogContent>) {
  const content = (
    <DialogContent className={cn("z-[50]", className)} {...props}>
      {children}
    </DialogContent>
  );
  return createPortal(content, document.body);
}

interface JobSummary {
  id: string;
  title: string;
  status: string;
  visibility?: string;
  shortlistCount: number;
  invitationCount: number;
}

const JOB_STATUS_LABELS: Record<string, string> = {
  DRAFT: "Nháp",
  PENDING: "Chờ duyệt",
  APPROVED: "Đang mở",
  REJECTED: "Từ chối",
  CLOSED: "Đã đóng",
  EXPIRED: "Hết hạn",
};

function formatJobOptionLabel(job: JobSummary): string {
  const statusLabel = JOB_STATUS_LABELS[job.status] || job.status;
  const scopePrefix = job.visibility === "PRIVATE" ? "Nội bộ • " : "";
  return `${job.title} (${scopePrefix}${statusLabel})`;
}

export const RecruitmentBoardPage: React.FC = () => {
  const { user } = useAuthStore();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const { id: jobIdFromUrl } = useParams<{ id: string }>();
  const isStaff = user?.role === "STAFF";
  const isHR = user?.role === "HR";

  // State
  const [jobSelection, setJobSelection] = useState<{ urlId?: string; jobId: string }>({
    urlId: jobIdFromUrl,
    jobId: jobIdFromUrl || "",
  });
  const [selectedCompanyOverride, setSelectedCompanyOverride] = useState<string>("");
  const [selectedCard, setSelectedCard] = useState<BoardCard | null>(null);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [activeStatusFilter, setActiveStatusFilter] = useState<RecruitmentStatus | "ALL">("ALL");

  // Interview scheduling state
  const [scheduleSlotDrafts, setScheduleSlotDrafts] = useState<SlotDraft[]>([]);
  const [scheduleDeadlineMode, setScheduleDeadlineMode] = useState<ResponseDeadlineMode>("NONE");
  const [scheduleCustomDeadline, setScheduleCustomDeadline] = useState<string>("");

  // Resolve JD hiện tại trên URL cho STAFF để tự động chọn đúng công ty & giữ fallback khi ngoài trang đầu
  const { data: urlJobDetail } = useQuery({
    queryKey: ["staff", "board-url-job", jobIdFromUrl],
    queryFn: async () => {
      if (!jobIdFromUrl) return null;
      try {
        const response = await api.get<{
          id: string;
          title: string;
          companyId?: string;
          companyName?: string;
          status?: string;
          visibility?: string;
        }>(`/jobs/${jobIdFromUrl}`, { silentError: true });
        return response.data;
      } catch {
        return null;
      }
    },
    enabled: isStaff && !!jobIdFromUrl,
    staleTime: 60000,
    retry: false,
  });

  // Fetch companies for STAFF via /staff/companies (bao gồm cả công ty chỉ có Private/IOC JD)
  const { data: companiesList = [] } = useQuery({
    queryKey: ["staff", "companies", "board-filter"],
    queryFn: async () => {
      const response = await staffCompaniesApi.list({ page: 0, size: 100 });
      return response.data?.items ?? [];
    },
    enabled: isStaff,
    staleTime: 60000,
  });

  const companies = useMemo(() => {
    const companyMap = new Map<string, string>();
    companiesList.forEach((company) => {
      if (company.id && company.name) {
        companyMap.set(company.id, company.name);
      }
    });
    if (urlJobDetail?.companyId && !companyMap.has(urlJobDetail.companyId)) {
      companyMap.set(urlJobDetail.companyId, urlJobDetail.companyName || "Doanh nghiệp");
    }
    return Array.from(companyMap.entries()).map(([id, name]) => ({ id, name }));
  }, [companiesList, urlJobDetail]);

  const selectedCompanyId = selectedCompanyOverride || urlJobDetail?.companyId || companies[0]?.id || "";
  const selectedCompanyName =
    companies.find((c) => c.id === selectedCompanyId)?.name ||
    (selectedCompanyId && urlJobDetail?.companyId === selectedCompanyId ? urlJobDetail.companyName : undefined);

  // Fetch jobs for selected company (STAFF via /staff/jobs để lấy đủ JD PUBLIC + PRIVATE/IOC) or HR's jobs
  const { data: jobs = [], isLoading: isLoadingJobs } = useQuery<JobSummary[]>({
    queryKey: isStaff ? ["staff", "jobs", "company", selectedCompanyId, urlJobDetail?.id] : ["jobs", "hr"],
    queryFn: async () => {
      if (isStaff && selectedCompanyId) {
        const response = await staffJobsApi.getStaffJobs({
          companyId: selectedCompanyId,
          page: 0,
          size: 100,
        });
        const mapped: JobSummary[] = (response.data?.items ?? []).map((j) => ({
          id: j.id,
          title: j.title || "Chưa đặt tiêu đề",
          status: j.status,
          visibility: j.visibility,
          shortlistCount: 0,
          invitationCount: 0,
        }));
        if (
          urlJobDetail?.id &&
          urlJobDetail.companyId === selectedCompanyId &&
          !mapped.some((j) => j.id === urlJobDetail.id)
        ) {
          mapped.unshift({
            id: urlJobDetail.id,
            title: urlJobDetail.title || "Tin tuyển dụng",
            status: urlJobDetail.status || "APPROVED",
            visibility: urlJobDetail.visibility,
            shortlistCount: 0,
            invitationCount: 0,
          });
        }
        return mapped;
      }
      const response = await jobCandidatesApi.getJobSummaries();
      return (response.data ?? []).map((j: JobSummaryItem) => ({
        id: j.id,
        title: j.title || "Chưa đặt tiêu đề",
        status: j.status,
        shortlistCount: j.shortlistCount,
        invitationCount: j.invitationCount,
      }));
    },
    enabled: isStaff ? !!selectedCompanyId : isHR,
    staleTime: 60000,
  });

  const explicitJobId =
    jobSelection.urlId === jobIdFromUrl ? jobSelection.jobId : jobIdFromUrl || "";
  const selectedJobId = explicitJobId || jobs[0]?.id || "";

  // Đồng bộ URL khi STAFF đổi công ty và hệ thống tự chọn JD đầu tiên của công ty mới
  useEffect(() => {
    if (!isStaff || !selectedCompanyOverride || explicitJobId || !jobs[0]?.id) {
      return;
    }
    const nextJobId = jobs[0].id;
    navigate(`/staff/jobs/${nextJobId}/board`, { replace: true });
  }, [isStaff, selectedCompanyOverride, explicitJobId, jobs, navigate]);

  // Fetch board data
  const { data: boardData, isLoading: isLoadingBoard, error: boardError, refetch: refetchBoard } = useQuery({
    queryKey: boardKeys.detail(selectedJobId),
    queryFn: () => boardApi.getBoard(selectedJobId),
    enabled: !!selectedJobId,
    staleTime: 30000,
  });

  // Handle job selection
  const handleJobSelect = useCallback((jobId: string) => {
    setJobSelection({ urlId: jobId, jobId });
    setSelectedCard(null);
    setSidebarOpen(false);
    if (jobId) {
      navigate(`/${isStaff ? "staff" : "hr"}/jobs/${jobId}/board`, { replace: true });
    }
  }, [navigate, isStaff]);

  // Get selected job for display
  const selectedJob = jobs.find((j) => j.id === selectedJobId);
  const selectedJobTitle =
    selectedJob?.title ||
    (selectedJobId && urlJobDetail?.id === selectedJobId ? urlJobDetail.title : undefined) ||
    boardData?.data?.jobTitle ||
    "Chọn tin tuyển dụng...";

  // Handle card click
  const handleCardClick = useCallback((card: BoardCard) => {
    setSelectedCard(card);
    setSidebarOpen(true);
  }, []);

  // Dialog state
  const [scheduleInterviewDialogOpen, setScheduleInterviewDialogOpen] = useState(false);
  const [scheduleMinDateTime, setScheduleMinDateTime] = useState(() => toLocalDateTimeInput(new Date()));
  const [recordResultDialogOpen, setRecordResultDialogOpen] = useState(false);
  const [sendOfferDialogOpen, setSendOfferDialogOpen] = useState(false);
  const [offerMinDateTime, setOfferMinDateTime] = useState(() => toLocalDateTimeInput(new Date()));

  // Interview scheduling form state
  const [scheduleForm, setScheduleForm] = useState({
    roundName: "",
    interviewerEmail: "",
  });

  // Record result form state
  const [recordResultForm, setRecordResultForm] = useState({
    roundId: "",
    result: "PENDING" as InterviewRoundResult,
    score: "",
    note: "",
    editReason: "",
  });

  // Send offer form state
  const [sendOfferForm, setSendOfferForm] = useState({
    position: "",
    salary: "",
    startDate: "",
    workLocation: "",
    responseDeadline: "",
    note: "",
    companyName: "",
  });

  // Handle open CV snapshot
  const handleOpenCvSnapshot = useCallback(async (applicationId: string) => {
    try {
      await recruitmentApi.openCvSnapshot(applicationId);
    } catch {
      toast.error("Không thể mở CV đính kèm hoặc ứng viên chưa có CV");
    }
  }, []);

  // Schedule interview - open dialog
  const handleScheduleInterview = useCallback(() => {
    if (!selectedCard) return;
    setScheduleMinDateTime(toLocalDateTimeInput(new Date()));
    setScheduleInterviewDialogOpen(true);
    setScheduleForm({
      roundName: "Vòng phỏng vấn 1",
      interviewerEmail: "",
    });
    setScheduleSlotDrafts([createDefaultSlotDraft()]);
    setScheduleDeadlineMode("NONE");
    setScheduleCustomDeadline("");
  }, [selectedCard]);

  // Transition status mutation
  const transitionMutation = useMutation({
    mutationFn: ({ applicationId, toStatus, reason }: { applicationId: string; toStatus: RecruitmentStatus; reason?: string }) =>
      boardApi.transitionStatus(applicationId, { toStatus, reason }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      toast.success("Cập nhật trạng thái thành công");
    },
    onError: (error: unknown, variables) => {
      const err = error as { response?: { data?: { message?: string } }; message?: string };
      const fallbackLabel = variables?.toStatus ? BOARD_COLUMN_LABELS[variables.toStatus] : "trạng thái mới";
      const rawMessage = err.response?.data?.message || err.message;
      const errorMessage = rawMessage
        ? localizeErrorMessage(rawMessage)
        : `Không thể chuyển sang "${fallbackLabel}"`;
      toast.error(errorMessage);
    },
  });

  // Find card's status from board data
  const boardColumns = boardData?.data?.columns;
  const getCardStatus = useCallback((card: BoardCard): RecruitmentStatus | null => {
    if (!boardColumns) return null;
    const column = boardColumns.find((col) =>
      col.items.some((item) => item.applicationId === card.applicationId)
    );
    return (column?.status as RecruitmentStatus) ?? null;
  }, [boardColumns]);

  // Fetch interview rounds and review details for the selected card
  const { data: reviewDetails, isLoading: roundsLoading } = useQuery({
    queryKey: ["recruitment", "rounds", selectedCard?.applicationId],
    queryFn: async () => {
      if (!selectedCard) return null;
      const response = await recruitmentApi.getReviewDetails(selectedCard.applicationId);
      return response.data;
    },
    enabled: !!selectedCard,
    staleTime: 30000,
  });

  // Fetch candidate profile info for the selected card (silent fallback if private/not found)
  const { data: candidateProfile } = useQuery({
    queryKey: ["candidate", "profile-detail", selectedCard?.candidateId],
    queryFn: async () => {
      if (!selectedCard?.candidateId) return null;
      try {
        const res = await api.get<import("../../api/endpoints/candidates.api").CandidateSearchItem>(
          `/candidates/${selectedCard.candidateId}`,
          { silentError: true }
        );
        return res.data;
      } catch {
        return null;
      }
    },
    enabled: !!selectedCard?.candidateId,
    staleTime: 60000,
    retry: false,
  });

  const rounds = useMemo(() => reviewDetails?.rounds || [], [reviewDetails]);

  // Handle quick actions from Kanban card
  const handleQuickAction = useCallback((card: BoardCard, action: 'cv' | 'interview' | 'status' | 'reject') => {
    const currentStatus = getCardStatus(card);
    switch (action) {
      case 'cv':
        void handleOpenCvSnapshot(card.applicationId);
        break;
      case 'interview':
        setSelectedCard(card);
        setSidebarOpen(true);
        setScheduleMinDateTime(toLocalDateTimeInput(new Date()));
        setScheduleInterviewDialogOpen(true);
        setScheduleForm({
          roundName: "Vòng phỏng vấn 1",
          interviewerEmail: "",
        });
        setScheduleSlotDrafts([createDefaultSlotDraft()]);
        setScheduleDeadlineMode("NONE");
        setScheduleCustomDeadline("");
        break;
      case 'status': {
        const nextStatusMap: Partial<Record<RecruitmentStatus, RecruitmentStatus>> = {
          SUBMITTED: "SCREENING",
          SCREENING: "INTERVIEW",
          OFFER: "HIRED",
        };
        const nextStatus = currentStatus ? nextStatusMap[currentStatus] : undefined;
        if (nextStatus) {
          transitionMutation.mutate({
            applicationId: card.applicationId,
            toStatus: nextStatus,
            reason: "Chuyển bước nhanh từ bảng Kanban",
          });
        } else {
          setSelectedCard(card);
          setSidebarOpen(true);
        }
        break;
      }
      case 'reject':
        transitionMutation.mutate({
          applicationId: card.applicationId,
          toStatus: "REJECTED",
          reason: "Loại ứng viên từ bảng Kanban",
        });
        break;
    }
  }, [getCardStatus, handleOpenCvSnapshot, transitionMutation]);

  // Handle record result - open dialog
  const handleRecordResult = useCallback(() => {
    if (!selectedCard) return;
    const defaultRound = rounds.find((r) => r.result === "PENDING") || rounds[0];
    setRecordResultDialogOpen(true);
    setRecordResultForm({
      roundId: defaultRound?.id || "",
      result: defaultRound && defaultRound.result !== "PENDING" ? defaultRound.result : "PENDING",
      score: defaultRound?.score !== null && defaultRound?.score !== undefined ? String(defaultRound.score) : "",
      note: defaultRound?.note || "",
      editReason: "",
    });
  }, [selectedCard, rounds]);

  // Handle send offer - open dialog for a specific card or currently selected card
  const openSendOfferForCard = useCallback((card: BoardCard) => {
    setOfferMinDateTime(toLocalDateTimeInput(new Date()));
    setSelectedCard(card);
    setSendOfferDialogOpen(true);
    setSendOfferForm({
      position: selectedJob?.title || "",
      salary: "",
      startDate: "",
      workLocation: "",
      responseDeadline: "",
      note: "",
      companyName: "",
    });
  }, [selectedJob?.title]);

  const handleSendOffer = useCallback(() => {
    if (!selectedCard) return;
    openSendOfferForCard(selectedCard);
  }, [selectedCard, openSendOfferForCard]);

  // Handle select round detail
  const cardStatus = selectedCard ? getCardStatus(selectedCard) : null;
  const [detailInterviewItem, setDetailInterviewItem] = useState<CompanyInterviewItem | null>(null);
  const [fallbackRoundDetail, setFallbackRoundDetail] = useState<InterviewRoundSummary | null>(null);

  const handleSelectRoundDetail = useCallback((round: InterviewRoundSummary) => {
    if (!selectedCard) return;
    if (round.schedule) {
      const schedule = round.schedule as typeof round.schedule & {
        recordingStatus?: CompanyInterviewItem["recordingStatus"];
        recordingDurationSeconds?: number | null;
        recordingSizeBytes?: number | null;
        recordedAt?: string | null;
      };
      setDetailInterviewItem({
        scheduleId: schedule.id,
        roundId: round.id,
        recruitmentId: selectedCard.applicationId,
        jobId: selectedJobId,
        candidateId: selectedCard.candidateId,
        candidateEmail: reviewDetails?.candidateEmail ?? selectedCard.candidateName,
        roundNo: round.roundNo,
        roundName: round.name,
        interviewerEmail: round.interviewerEmail,
        startAt: schedule.startAt,
        endAt: schedule.endAt,
        meetUrl: schedule.meetUrl,
        status: schedule.status,
        reminded24hAt: schedule.reminded24hAt,
        reminded1hAt: schedule.reminded1hAt,
        roundResult: round.result,
        roundScore: round.score,
        roundNote: round.note,
        roundScoreEditCount: round.scoreEditCount,
        maxRoundScoreEdits: round.maxScoreEdits,
        roundScoreLocked: round.scoreLocked,
        recruitmentStatus: getCardStatus(selectedCard),
        recordingStatus: schedule.recordingStatus,
        recordingDurationSeconds: schedule.recordingDurationSeconds,
        recordingSizeBytes: schedule.recordingSizeBytes,
        recordedAt: schedule.recordedAt,
      });
    } else {
      setFallbackRoundDetail(round);
    }
  }, [selectedCard, selectedJobId, reviewDetails?.candidateEmail, getCardStatus]);

  // Handle sidebar close
  const handleSidebarClose = useCallback(() => {
    setSidebarOpen(false);
    setSelectedCard(null);
  }, []);

  // Quick transition from sidebar
  const handleQuickTransition = useCallback(
    (toStatus: RecruitmentStatus) => {
      if (!selectedCard) return;
      transitionMutation.mutate({
        applicationId: selectedCard.applicationId,
        toStatus,
        reason: `Chuyển trạng thái nhanh từ sidebar`,
      });
      handleSidebarClose();
    },
    [selectedCard, transitionMutation, handleSidebarClose],
  );

  // ===== MUTATIONS =====

  // Propose interview slots
  const proposeSlotsMutation = useMutation({
    mutationFn: ({ roundId, slots, responseDeadline }: { roundId: string; slots: InterviewSlotInput[]; responseDeadline?: string }) =>
      interviewsApi.proposeSlots(roundId, slots, responseDeadline),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      queryClient.invalidateQueries({ queryKey: ["recruitment", "rounds", selectedCard?.applicationId] });
      toast.success("Đã tạo vòng phỏng vấn và đề xuất khung giờ");
      setScheduleInterviewDialogOpen(false);
    },
    onError: (error: unknown) => {
      const err = error as { response?: { data?: { message?: string } }; message?: string };
      toast.error(err.response?.data?.message || err.message || "Không thể đề xuất khung giờ phỏng vấn");
    },
  });

  // Create interview round
  const createRoundMutation = useMutation({
    mutationFn: (data: { name: string; interviewerEmail?: string; slots: InterviewSlotInput[]; responseDeadline?: string }) =>
      recruitmentApi.createRound(selectedCard!.applicationId, {
        name: data.name,
        interviewerEmail: data.interviewerEmail,
      }),
    onSuccess: (response, variables) => {
      const roundId = response.data.id;
      if (variables.slots.length > 0) {
        proposeSlotsMutation.mutate({
          roundId,
          slots: variables.slots,
          responseDeadline: variables.responseDeadline,
        });
      } else {
        queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
        queryClient.invalidateQueries({ queryKey: ["recruitment", "rounds", selectedCard?.applicationId] });
        toast.success("Đã tạo vòng phỏng vấn");
        setScheduleInterviewDialogOpen(false);
      }
    },
    onError: (error: unknown) => {
      const err = error as { response?: { data?: { message?: string } }; message?: string };
      toast.error(err.response?.data?.message || err.message || "Không thể tạo vòng phỏng vấn");
    },
  });

  // Record interview result
  const recordResultMutation = useMutation({
    mutationFn: ({ roundId, data }: { roundId: string; data: { result: InterviewRoundResult; score?: number | null; note?: string; editReason?: string } }) =>
      recruitmentApi.updateRound(selectedCard!.applicationId, roundId, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      queryClient.invalidateQueries({ queryKey: ["recruitment", "rounds", selectedCard?.applicationId] });
      toast.success("Đã lưu kết quả phỏng vấn");
      setRecordResultDialogOpen(false);
    },
    onError: (error: unknown) => {
      const err = error as { response?: { data?: { message?: string } }; message?: string };
      toast.error(err.response?.data?.message || err.message || "Không thể lưu kết quả phỏng vấn");
    },
  });

  // Send offer
  const sendOfferMutation = useMutation({
    mutationFn: (data: { position: string; salary: number; startDate: string; workLocation: string; responseDeadline: string; note?: string; companyName?: string }) =>
      offersApi.sendOffer(selectedCard!.applicationId, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      queryClient.invalidateQueries({ queryKey: ["recruitment", "rounds", selectedCard?.applicationId] });
      toast.success("Đã gửi Offer cho ứng viên");
      setSendOfferDialogOpen(false);
    },
    onError: (error: unknown) => {
      const err = error as { response?: { data?: { message?: string } }; message?: string };
      const rawMessage = err.response?.data?.message || err.message;
      toast.error(rawMessage ? localizeErrorMessage(rawMessage) : "Không thể gửi Offer");
    },
  });

  // Valid transitions for current card (must match backend RecruitmentTransitionPolicy)
  // Server is the source of truth - this is for FE display only
  // INTERVIEW → OFFER is done via UT-07 send-offer API, not via transition
  const validTransitions: Record<RecruitmentStatus, RecruitmentStatus[]> = {
    SUBMITTED: ["SCREENING", "REJECTED"],
    SCREENING: ["INTERVIEW", "REJECTED"],
    INTERVIEW: ["REJECTED"],
    OFFER: ["HIRED", "REJECTED"],
    HIRED: [],
    REJECTED: [],
    WITHDRAWN: [],
  };

  const availableTransitions = cardStatus ? validTransitions[cardStatus] ?? [] : [];

  // Collect candidate IDs whose board card only has email / missing name, so we can resolve real fullName from profile-service
  const candidateIdsNeedingName = useMemo(() => {
    const cols = boardData?.data?.columns;
    if (!cols) return [];
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    const ids = new Set<string>();
    cols.forEach((col) => {
      col.items.forEach((item) => {
        if (
          item.candidateId &&
          (!item.candidateName ||
            item.candidateName === "Không có tên" ||
            emailRegex.test(item.candidateName))
        ) {
          ids.add(item.candidateId);
        }
      });
    });
    return Array.from(ids);
  }, [boardData?.data]);

  const candidateProfileQueries = useQueries({
    queries: candidateIdsNeedingName.map((candidateId) => ({
      queryKey: ["candidate", "profile-detail", candidateId] as const,
      queryFn: async () => {
        try {
          const res = await api.get<import("../../api/endpoints/candidates.api").CandidateSearchItem>(
            `/candidates/${candidateId}`,
            { silentError: true }
          );
          return res.data;
        } catch {
          return null;
        }
      },
      staleTime: 5 * 60_000,
      retry: false,
    })),
  });

  const candidateNameById = useMemo(() => {
    const map = new Map<string, string>();
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    candidateIdsNeedingName.forEach((id, idx) => {
      const profile = candidateProfileQueries[idx]?.data;
      if (profile?.fullName && !emailRegex.test(profile.fullName)) {
        map.set(id, profile.fullName);
      }
    });
    return map;
  }, [candidateIdsNeedingName, candidateProfileQueries]);

  // Enrich board data with real candidate names and filter by active status filter
  const filteredBoardData = useMemo(() => {
    const boardResponse = boardData?.data;
    if (!boardResponse) return undefined;

    const enrichedColumns = boardResponse.columns.map((col) => ({
      ...col,
      items: col.items.map((item) => {
        const realName = candidateNameById.get(item.candidateId);
        if (!realName) return item;
        const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
        const email = item.candidateEmail || (emailRegex.test(item.candidateName) ? item.candidateName : "");
        return {
          ...item,
          candidateName: realName,
          candidateEmail: email,
        };
      }),
    }));

    if (activeStatusFilter === "ALL") {
      return { ...boardResponse, columns: enrichedColumns };
    }

    return {
      ...boardResponse,
      columns: enrichedColumns.filter((col) => col.status === activeStatusFilter),
    };
  }, [boardData?.data, candidateNameById, activeStatusFilter]);

  // Handle company selection for STAFF
  const handleCompanySelect = useCallback((companyId: string) => {
    setSelectedCompanyOverride(companyId);
    setJobSelection({ urlId: jobIdFromUrl, jobId: "" });
    setSelectedCard(null);
    setSidebarOpen(false);
  }, [jobIdFromUrl]);

  // Export board CSV
  const handleExportCsv = useCallback(() => {
    const board = boardData?.data;
    if (!board) {
      toast.error("Chưa có dữ liệu bảng để xuất");
      return;
    }
    const rows = [
      ["Trạng thái", "Mã đơn", "Ứng viên", "Email", "Điểm khớp (%)", "Ngày nộp", "Lịch PV tiếp theo"],
    ];
    board.columns.forEach((col) => {
      const label = BOARD_COLUMN_LABELS[col.status] || col.status;
      col.items.forEach((item) => {
        rows.push([
          label,
          item.applicationId,
          item.candidateName || "",
          item.candidateEmail || "",
          item.matchScore !== null && item.matchScore !== undefined ? String(item.matchScore) : "",
          item.appliedAt || "",
          item.nextInterviewAt || "",
        ]);
      });
    });
    const csvContent =
      "\uFEFF" +
      rows
        .map((r) => r.map((v) => `"${String(v).replace(/"/g, '""')}"`).join(","))
        .join("\n");
    const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `kanban-${board.jobId.slice(0, 8)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    toast.success("Đã xuất báo cáo CSV");
  }, [boardData?.data]);

  // Render header actions based on role
  const renderHeaderActions = () => {
    if (isStaff) {
      return (
        <div className="flex flex-wrap items-center gap-2">
          <Select value={selectedCompanyId} onValueChange={handleCompanySelect} displayValue={selectedCompanyName}>
            <SelectTrigger className="w-[220px] sm:w-[250px]">
              <SelectValue placeholder="Chọn công ty..." />
            </SelectTrigger>
            <SelectContent>
              {companies.map((company) => (
                <SelectItem key={company.id} value={company.id}>
                  {company.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Select value={selectedJobId} onValueChange={handleJobSelect} disabled={!selectedCompanyId || isLoadingJobs || jobs.length === 0} displayValue={selectedJobTitle}>
            <SelectTrigger className="w-[260px] sm:w-[300px]">
              <SelectValue placeholder="Chọn tin tuyển dụng..." />
            </SelectTrigger>
            <SelectContent>
              {isLoadingJobs ? (
                <div className="py-2 text-center text-sm text-muted">Đang tải danh sách tin tuyển dụng...</div>
              ) : jobs.length === 0 ? (
                <div className="py-2 text-center text-sm text-muted">Công ty chưa có tin tuyển dụng nào</div>
              ) : (
                jobs.map((job) => (
                  <SelectItem key={job.id} value={job.id}>
                    {formatJobOptionLabel(job)}
                  </SelectItem>
                ))
              )}
            </SelectContent>
          </Select>
        </div>
      );
    }

    if (isHR) {
      return (
        <div className="flex items-center gap-2">
          <Select value={selectedJobId} onValueChange={handleJobSelect} disabled={isLoadingJobs || jobs.length === 0} displayValue={selectedJobTitle}>
            <SelectTrigger className="w-[280px] sm:w-[340px]">
              <SelectValue placeholder="Chọn tin tuyển dụng..." />
            </SelectTrigger>
            <SelectContent>
              {isLoadingJobs ? (
                <div className="py-2 text-center text-sm text-muted">Đang tải danh sách tin tuyển dụng...</div>
              ) : jobs.length === 0 ? (
                <div className="py-2 text-center text-sm text-muted">Chưa có tin tuyển dụng nào</div>
              ) : (
                jobs.map((job) => (
                  <SelectItem key={job.id} value={job.id}>
                    {formatJobOptionLabel(job)}
                  </SelectItem>
                ))
              )}
            </SelectContent>
          </Select>
        </div>
      );
    }

    return null;
  };

  // Helper to format JD ID - show shortened version with copy on click
  const formatJobId = (id: string) => {
    if (!id) return "—";
    // Show first 8 chars + last 4 chars for readability
    if (id.length > 16) {
      return `${id.slice(0, 8)}...${id.slice(-4)}`;
    }
    return id;
  };

  // Copy to clipboard helper
  const copyToClipboard = (text: string, label: string) => {
    navigator.clipboard.writeText(text);
    toast.success(`Đã copy ${label}: ${text}`);
  };

  if (!selectedJobId) {
    return (
      <div className="flex-1 flex flex-col">
        {/* Header */}
        <div className="flex items-center justify-between mb-6">
          <div>
            <h1 className="text-2xl font-bold text-foreground">Bảng Kanban Tuyển Dụng</h1>
            <p className="text-muted mt-1">
              Quản lý ứng viên theo quy trình tuyển dụng trực quan
            </p>
          </div>
          <div className="flex items-center gap-2">
            {renderHeaderActions()}
          </div>
        </div>

        {/* Empty State */}
        <Card className="flex-1 flex items-center justify-center">
          <div className="text-center py-12">
            <Building2 className="h-16 w-16 text-muted mx-auto mb-4 opacity-50" />
            <h3 className="text-lg font-medium text-foreground mb-2">Chưa chọn tin tuyển dụng</h3>
            <p className="text-muted mb-6">
              {isStaff
                ? "Vui lòng chọn công ty và tin tuyển dụng để xem bảng Kanban"
                : "Vui lòng chọn tin tuyển dụng để xem bảng Kanban"}
            </p>
            {isStaff && !companies.length && (
              <p className="text-sm text-muted">Không có công ty nào trong hệ thống</p>
            )}
          </div>
        </Card>
      </div>
    );
  }

  return (
    <div className="flex-1 flex flex-col bg-background/60 p-3 sm:p-4 rounded-xl">
      {/* Header - Modern SaaS/ATS Design */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 mb-4 flex-shrink-0 p-4 bg-surface rounded-xl border border-border shadow-sm">
        <div className="flex items-center gap-3 flex-wrap sm:flex-nowrap min-w-0">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="p-2 bg-orange-100 rounded-lg shrink-0">
              <Briefcase className="h-5 w-5 text-orange-600" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h1 className="text-xl font-bold text-foreground truncate">Bảng Kanban Tuyển Dụng</h1>
                {isStaff && (
                  <Badge variant="outline" size="sm" className="bg-blue-50 border-blue-200 text-blue-700 shrink-0">
                    Chế độ chỉ đọc (STAFF)
                  </Badge>
                )}
              </div>
              <div className="flex items-center gap-3 mt-1 flex-wrap">
                <p className="text-sm text-muted truncate max-w-[300px]">
                  {boardData?.data?.jobTitle || jobs.find((j) => j.id === selectedJobId)?.title || "Tin tuyển dụng"}
                </p>
                <span className="flex items-center gap-1 text-xs text-slate-400 bg-slate-100 px-2 py-0.5 rounded font-mono whitespace-nowrap shrink-0 cursor-pointer hover:bg-slate-200/70 transition-colors"
                      onClick={() => copyToClipboard(selectedJobId, "ID tin tuyển dụng")}
                      title="Click để copy ID"
                      role="button"
                      tabIndex={0}
                      onKeyDown={(e) => e.key === 'Enter' && copyToClipboard(selectedJobId, "ID tin tuyển dụng")}>
                  <span>JD:</span>
                  <span className="text-muted">{formatJobId(selectedJobId)}</span>
                  <Copy className="h-3 w-3 opacity-50 hover:opacity-100 transition-opacity" />
                </span>
              </div>
            </div>
          </div>
          {isStaff && selectedCompanyId && (
            <Badge variant="outline" size="sm" className="bg-background/60 border-border text-muted shrink-0">
              <Building2 className="h-3 w-3 mr-1" />
              {companies.find((c) => c.id === selectedCompanyId)?.name || "Công ty"}
            </Badge>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2 shrink-0">
          {renderHeaderActions()}
          <Button
            variant="outline"
            size="sm"
            onClick={handleExportCsv}
            disabled={!boardData?.data}
            className="bg-surface text-red-700 hover:bg-red-50 border-red-300"
          >
            <Download className="h-4 w-4 mr-1" />
            Xuất báo cáo
          </Button>
        </div>
      </div>

      {/* Pipeline Statistics Dashboard */}
      <PipelineStatsDashboard
        boardData={boardData?.data}
        onSelectStatus={setActiveStatusFilter}
      />

      {/* Status Filter Tabs - Modern filter bar */}
      <div className="mb-4 flex-shrink-0">
        <div className="flex flex-wrap gap-2">
          {["ALL", ...BOARD_COLUMNS].map((status) => {
            const statusKey = status as "ALL" | RecruitmentStatus;
            const isActive = activeStatusFilter === statusKey;
            const isAll = statusKey === "ALL";

            // For "ALL" tab, show total count from all columns
            const totalCount = boardData?.data?.columns.reduce((sum, c) => sum + c.count, 0) || 0;
            const column = boardData?.data?.columns.find((c) => c.status === statusKey);
            const count = isAll ? totalCount : (column?.count ?? 0);

            const dotClass = isAll ? "" : (COLUMN_DOT_COLORS[statusKey as RecruitmentStatus] || "bg-slate-400");

            return (
              <button
                key={statusKey}
                type="button"
                onClick={() => setActiveStatusFilter(statusKey)}
                className={cn(
                  "flex items-center gap-1.5 px-3 py-1.5 rounded-full text-sm font-medium transition-all duration-200",
                  "shadow-sm border",
                  isActive
                    ? "bg-surface border-orange-300 text-orange-700 shadow-orange-100/50"
                    : "bg-surface border-border text-muted hover:border-border hover:bg-background/60"
                )}
              >
                {!isAll && (
                  <span className={cn("w-2 h-2 rounded-full", dotClass)} />
                )}
                <span>{status === "ALL" ? "Tất cả" : BOARD_COLUMN_LABELS[status as RecruitmentStatus] || status}</span>
                <span className={cn("px-1.5 py-0.5 text-[10px] font-semibold rounded-full",
                  isActive ? "bg-orange-100 text-orange-700" : "bg-slate-100 text-muted"
                )}>
                  {count}
                </span>
              </button>
            );
          })}
          <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-surface border border-border text-sm font-medium text-muted ml-auto">
            <Users className="h-3.5 w-3.5" />
            <span>Tổng: {boardData?.data?.columns.reduce((sum, c) => sum + c.count, 0) || 0}</span>
          </div>
        </div>
      </div>

      {/* Main Content */}
      <div className="flex-1 flex flex-row gap-4 min-h-0">
        {/* Kanban Board */}
        <div className="flex-1 min-w-0 h-full">
          {isLoadingBoard ? (
            <Card className="h-full flex items-center justify-center">
              <div className="flex flex-col items-center gap-4 text-muted">
                <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-primary" />
                <span>Đang tải bảng Kanban...</span>
              </div>
            </Card>
          ) : boardError ? (
            <Card className="h-full flex items-center justify-center">
              <div className="text-center text-danger">
                <p>Không thể tải dữ liệu bảng Kanban</p>
                <Button variant="outline" size="sm" onClick={() => refetchBoard()} className="mt-2">
                  Thử lại
                </Button>
              </div>
            </Card>
          ) : filteredBoardData ? (
            <KanbanBoard
              boardData={filteredBoardData}
              isReadOnly={isStaff}
              onCardClick={handleCardClick}
              onQuickViewCv={(_, applicationId) => {
                void handleOpenCvSnapshot(applicationId);
              }}
              onQuickActions={handleQuickAction}
              onRequestSendOffer={openSendOfferForCard}
              selectedJobId={selectedJobId}
            />
          ) : null}
        </div>

        {/* Right Sidebar */}
        {sidebarOpen && selectedCard && (
          <BoardSidebar
            card={selectedCard}
            status={cardStatus!}
            isOpen={sidebarOpen}
            onClose={handleSidebarClose}
            isReadOnly={isStaff}
            jobTitle={boardData?.data?.jobTitle || selectedJob?.title}
            availableTransitions={availableTransitions}
            onTransition={handleQuickTransition}
            onScheduleInterview={handleScheduleInterview}
            transitionMutation={transitionMutation}
            rounds={rounds}
            roundsLoading={roundsLoading}
            reviewDetails={reviewDetails}
            candidateProfile={candidateProfile}
            detailPath={isStaff ? `/staff/applications/${selectedCard.applicationId}` : `/hr/applications/${selectedCard.applicationId}`}
            onViewCv={() => {
              void handleOpenCvSnapshot(selectedCard.applicationId);
            }}
            onSelectRoundDetail={handleSelectRoundDetail}
            onEvaluateRound={(round) => {
              setRecordResultForm({
                roundId: round.id,
                result: round.result ?? "PENDING",
                score:
                  round.score !== null && round.score !== undefined
                    ? String(round.score)
                    : "",
                note: round.note ?? "",
                editReason: "",
              });
              setRecordResultDialogOpen(true);
            }}
            onWatchRecording={handleSelectRoundDetail}
            onRecordResult={handleRecordResult}
            onSendOffer={handleSendOffer}
          />
        )}

        {detailInterviewItem && (
          <InterviewDetailModal
            item={detailInterviewItem}
            onClose={() => setDetailInterviewItem(null)}
            onOpenApplication={(recId) => {
              setDetailInterviewItem(null);
              navigate(isStaff ? `/staff/applications/${recId}` : `/hr/applications/${recId}`);
            }}
          />
        )}

        <Dialog
          open={Boolean(fallbackRoundDetail)}
          onOpenChange={(open) => {
            if (!open) setFallbackRoundDetail(null);
          }}
        >
          <DialogWrapper className="max-w-lg max-h-[90vh] overflow-y-auto">
            <DialogHeader>
              <DialogTitle>
                Chi tiết vòng phỏng vấn {fallbackRoundDetail ? `— Vòng ${fallbackRoundDetail.roundNo}` : ""}
              </DialogTitle>
            </DialogHeader>
            {fallbackRoundDetail && (
              <div className="p-4 space-y-3 text-sm">
                <div>
                  <span className="text-muted">Tên vòng: </span>
                  <strong className="text-foreground">{fallbackRoundDetail.name}</strong>
                </div>
                <div>
                  <span className="text-muted">Người phỏng vấn: </span>
                  <strong className="text-foreground">
                    {fallbackRoundDetail.interviewerEmail || "Chưa gán"}
                  </strong>
                </div>
                <div>
                  <span className="text-muted">Kết quả: </span>
                  <strong className="text-foreground">{fallbackRoundDetail.result}</strong>
                  {fallbackRoundDetail.score !== null && fallbackRoundDetail.score !== undefined && (
                    <span className="ml-2 text-foreground font-semibold">
                      ({fallbackRoundDetail.score}/100 điểm)
                    </span>
                  )}
                </div>
                {fallbackRoundDetail.note && (
                  <div>
                    <span className="text-muted">Nhận xét: </span>
                    <p className="mt-1 rounded-lg border border-border bg-surface p-2.5 text-xs text-foreground">
                      {fallbackRoundDetail.note}
                    </p>
                  </div>
                )}
                <div className="flex justify-end gap-2 pt-3 border-t">
                  <Button variant="outline" size="sm" onClick={() => setFallbackRoundDetail(null)}>
                    Đóng
                  </Button>
                  {selectedCard && !isStaff && (
                    <Button
                      variant="primary"
                      size="sm"
                      onClick={() => {
                        setFallbackRoundDetail(null);
                        navigate(`/hr/applications/${selectedCard.applicationId}`);
                      }}
                    >
                      Xem hồ sơ &amp; Chấm kết quả
                    </Button>
                  )}
                </div>
              </div>
            )}
          </DialogWrapper>
        </Dialog>

        {/* Schedule Interview Dialog */}
        <Dialog open={scheduleInterviewDialogOpen} onOpenChange={setScheduleInterviewDialogOpen}>
      <DialogWrapper className="max-w-2xl max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Calendar className="h-5 w-5 text-primary" />
            Đặt lịch phỏng vấn
          </DialogTitle>
        </DialogHeader>
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <label className="text-sm font-medium text-foreground">Tên vòng phỏng vấn</label>
              <Input
                id="roundName"
                value={scheduleForm.roundName}
                onChange={(e: React.ChangeEvent<HTMLInputElement>) => setScheduleForm({ ...scheduleForm, roundName: e.target.value })}
                placeholder="Ví dụ: Vòng phỏng vấn 1, Technical..."
                className="h-10"
              />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium text-foreground">Email người phỏng vấn</label>
              <Input
                id="interviewerEmail"
                type="email"
                value={scheduleForm.interviewerEmail}
                onChange={(e: React.ChangeEvent<HTMLInputElement>) => setScheduleForm({ ...scheduleForm, interviewerEmail: e.target.value })}
                placeholder="interviewer@company.com"
                className="h-10"
              />
            </div>
          </div>
          <div className="space-y-2.5">
            <label className="text-sm font-medium text-foreground flex items-center gap-2">
              <Clock className="h-4 w-4 text-muted" />
              Khung giờ phỏng vấn (mỗi khung mặc định 60 phút)
            </label>
            <SlotDraftListEditor
              slotDrafts={scheduleSlotDrafts}
              minDateTime={scheduleMinDateTime}
              onChange={setScheduleSlotDrafts}
            />
          </div>
          <ResponseDeadlineSelector
            mode={scheduleDeadlineMode}
            onModeChange={setScheduleDeadlineMode}
            customValue={scheduleCustomDeadline}
            onCustomValueChange={setScheduleCustomDeadline}
            minDateTime={scheduleMinDateTime}
          />
          <div className="flex justify-end gap-3 pt-4 border-t border-border">
            <Button variant="outline" onClick={() => setScheduleInterviewDialogOpen(false)} className="px-5 bg-surface text-red-700 hover:bg-red-50 border-red-300">
              Hủy
            </Button>
            <Button
              onClick={() => {
                if (!selectedCard) return;
                const slotValidation = validateAndBuildSlotInputs(scheduleSlotDrafts);
                if (slotValidation.error || !slotValidation.slots) {
                  toast.error(slotValidation.error || "Khung giờ phỏng vấn không hợp lệ");
                  return;
                }
                const deadlineValidation = resolveResponseDeadlineIso(scheduleDeadlineMode, scheduleCustomDeadline);
                if (deadlineValidation.error) {
                  toast.error(deadlineValidation.error);
                  return;
                }
                createRoundMutation.mutate({
                  name: scheduleForm.roundName.trim(),
                  interviewerEmail: scheduleForm.interviewerEmail.trim() || undefined,
                  slots: slotValidation.slots,
                  responseDeadline: deadlineValidation.responseDeadline,
                });
              }}
              disabled={createRoundMutation.isPending || proposeSlotsMutation.isPending || !scheduleForm.roundName.trim() || scheduleSlotDrafts.some(s => !s.startAt)}
              className="px-5 bg-red-700 text-white hover:bg-red-800 border-red-700"
            >
              {createRoundMutation.isPending || proposeSlotsMutation.isPending ? (
                <span className="flex items-center gap-2">
                  <span className="animate-spin rounded-full h-4 w-4 border-b-2 border-current" />
                  Đang xử lý...
                </span>
              ) : (
                "Tạo lịch phỏng vấn"
              )}
            </Button>
          </div>
        </div>
      </DialogWrapper>
    </Dialog>

    {/* Record Interview Result Dialog */}
    <Dialog open={recordResultDialogOpen} onOpenChange={setRecordResultDialogOpen}>
      <DialogWrapper className="max-w-md max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Ghi kết quả phỏng vấn</DialogTitle>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <h4 className="text-sm font-medium text-foreground">Vòng phỏng vấn</h4>
            <Select
              value={recordResultForm.roundId}
              onValueChange={(v) => {
                const picked = rounds.find((r) => r.id === v);
                setRecordResultForm({
                  roundId: v,
                  result: picked ? picked.result : "PENDING",
                  score: picked?.score !== null && picked?.score !== undefined ? String(picked.score) : "",
                  note: picked?.note || "",
                  editReason: "",
                });
              }}
              disabled={rounds.length === 0}
            >
              <SelectTrigger>
                <SelectValue placeholder={rounds.length === 0 ? "Chưa có vòng phỏng vấn nào" : "Chọn vòng phỏng vấn"} />
              </SelectTrigger>
              <SelectContent>
                {rounds.length === 0 ? (
                  <div className="px-3 py-2 text-xs text-muted">Không có vòng phỏng vấn nào</div>
                ) : (
                  rounds.map((round) => (
                    <SelectItem key={round.id} value={round.id}>
                      Vòng {round.roundNo}: {round.name}
                    </SelectItem>
                  ))
                )}
              </SelectContent>
            </Select>
            {rounds.length === 0 && (
              <p className="text-xs text-muted">Chưa có vòng phỏng vấn nào cho đơn này. Hãy đặt lịch phỏng vấn trước.</p>
            )}
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <h4 className="text-sm font-medium text-foreground">Kết quả</h4>
              <Select value={recordResultForm.result} onValueChange={(v) => setRecordResultForm({ ...recordResultForm, result: v as "PENDING" | "PASS" | "FAIL" })}>
                <SelectTrigger>
                  <SelectValue placeholder="Chọn kết quả" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="PASS">Đậu</SelectItem>
                  <SelectItem value="FAIL">Rớt</SelectItem>
                  <SelectItem value="PENDING">Đang chờ</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Input
                label="Điểm số (0-100)"
                id="score"
                type="number"
                min={0}
                max={100}
                value={recordResultForm.score}
                onChange={(e: React.ChangeEvent<HTMLInputElement>) => setRecordResultForm({ ...recordResultForm, score: e.target.value })}
                placeholder="Ví dụ: 85"
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Textarea
              label="Ghi chú"
              id="note"
              value={recordResultForm.note}
              onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) => setRecordResultForm({ ...recordResultForm, note: e.target.value })}
              placeholder="Nhận xét thêm về ứng viên..."
              rows={3}
            />
          </div>
          {(() => {
            const targetRound = rounds.find((r) => r.id === recordResultForm.roundId);
            const targetMeta = getRoundScoreMeta({
              result: targetRound?.result,
              score: targetRound?.score,
              scoreEditCount: targetRound?.scoreEditCount,
              maxScoreEdits: targetRound?.maxScoreEdits,
              scoreLocked: targetRound?.scoreLocked,
              recruitmentStatus: cardStatus,
            });
            return (
              <>
                {targetMeta.isScored && targetMeta.isLocked && (
                  <p className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
                    Vòng này đã khóa sửa điểm ({targetMeta.editCount}/{targetMeta.maxEdits} lần hoặc đã chuyển bước).
                  </p>
                )}
                {targetMeta.isScored && !targetMeta.isLocked && (
                  <div className="space-y-1.5">
                    <Textarea
                      label={`Lý do sửa điểm * (lần ${targetMeta.editCount + 1}/${targetMeta.maxEdits})`}
                      id="recordEditReason"
                      value={recordResultForm.editReason}
                      onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) =>
                        setRecordResultForm({ ...recordResultForm, editReason: e.target.value })
                      }
                      placeholder="Nêu rõ lý do điều chỉnh điểm/kết quả (bắt buộc)..."
                      rows={2}
                    />
                  </div>
                )}
                <div className="flex justify-end gap-2 pt-4 border-t">
                  <Button variant="outline" onClick={() => setRecordResultDialogOpen(false)} className="bg-surface text-red-700 hover:bg-red-50 border-red-300">
                    Hủy
                  </Button>
                  {!targetMeta.isLocked && (
                    <Button
                      onClick={() => {
                        if (!selectedCard || !recordResultForm.roundId) return;
                        if (targetMeta.isScored && !recordResultForm.editReason.trim()) {
                          toast.error("Vui lòng nhập lý do khi sửa điểm phỏng vấn");
                          return;
                        }
                        recordResultMutation.mutate({
                          roundId: recordResultForm.roundId,
                          data: {
                            result: recordResultForm.result,
                            score: recordResultForm.score ? parseInt(recordResultForm.score) : null,
                            note: recordResultForm.note || undefined,
                            editReason: targetMeta.isScored ? recordResultForm.editReason.trim() : undefined,
                          },
                        });
                      }}
                      disabled={recordResultMutation.isPending || !recordResultForm.roundId}
                      className="bg-red-700 text-white hover:bg-red-800 border-red-700"
                    >
                      {recordResultMutation.isPending
                        ? "Đang lưu..."
                        : targetMeta.isScored
                        ? "Xác nhận sửa điểm"
                        : "Lưu kết quả"}
                    </Button>
                  )}
                </div>
              </>
            );
          })()}
        </div>
      </DialogWrapper>
    </Dialog>

    {/* Send Offer Dialog */}
    <Dialog open={sendOfferDialogOpen} onOpenChange={setSendOfferDialogOpen}>
      <DialogWrapper className="max-w-lg max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Gửi Offer</DialogTitle>
        </DialogHeader>
        <div className="space-y-4">
          <Input
            label="Vị trí *"
            id="position"
            value={sendOfferForm.position}
            onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, position: e.target.value })}
            placeholder="Ví dụ: Senior Java Developer"
          />
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Input
              label="Mức lương (VNĐ/tháng) *"
              id="salary"
              type="number"
              min={0}
              value={sendOfferForm.salary}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, salary: e.target.value })}
              placeholder="Ví dụ: 30000000"
            />
            <Input
              label="Địa điểm làm việc *"
              id="workLocation"
              value={sendOfferForm.workLocation}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, workLocation: e.target.value })}
              placeholder="Hà Nội / Remote / TP.HCM"
            />
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Input
              label="Ngày bắt đầu làm *"
              id="startDate"
              type="date"
              value={sendOfferForm.startDate}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, startDate: e.target.value })}
            />
            <Input
              label="Hạn phản hồi *"
              id="responseDeadline"
              type="datetime-local"
              min={offerMinDateTime}
              value={sendOfferForm.responseDeadline}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, responseDeadline: e.target.value })}
            />
          </div>
          <Input
            label="Tên công ty (ghi đè nếu khác)"
            id="companyName"
            value={sendOfferForm.companyName}
            onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, companyName: e.target.value })}
            placeholder="Để trống nếu dùng tên công ty mặc định"
          />
          <Textarea
            label="Ghi chú thêm"
            id="offerNote"
            value={sendOfferForm.note}
            onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) => setSendOfferForm({ ...sendOfferForm, note: e.target.value })}
            placeholder="Thông tin bổ sung cho offer..."
            rows={3}
          />
          <div className="flex justify-end gap-2 pt-4 border-t">
            <Button variant="outline" onClick={() => setSendOfferDialogOpen(false)} className="bg-surface text-red-700 hover:bg-red-50 border-red-300">
              Hủy
            </Button>
            <Button
              onClick={() => {
                if (!selectedCard) return;
                const salaryNum = Number(sendOfferForm.salary);
                const position = sendOfferForm.position.trim();
                const workLocation = sendOfferForm.workLocation.trim();
                if (!position || !workLocation || !sendOfferForm.startDate || !sendOfferForm.responseDeadline || Number.isNaN(salaryNum) || salaryNum <= 0) {
                  toast.error("Vui lòng nhập đầy đủ vị trí, mức lương (> 0), ngày bắt đầu, địa điểm và hạn phản hồi.");
                  return;
                }
                const deadlineDate = new Date(sendOfferForm.responseDeadline);
                if (Number.isNaN(deadlineDate.getTime()) || deadlineDate.getTime() <= Date.now()) {
                  toast.error("Hạn phản hồi offer phải hợp lệ và ở trong tương lai.");
                  return;
                }
                sendOfferMutation.mutate({
                  position,
                  salary: salaryNum,
                  startDate: sendOfferForm.startDate,
                  workLocation,
                  responseDeadline: deadlineDate.toISOString(),
                  note: sendOfferForm.note.trim() || undefined,
                  companyName: sendOfferForm.companyName.trim() || undefined,
                });
              }}
              disabled={sendOfferMutation.isPending || !sendOfferForm.position.trim() || !sendOfferForm.salary || !sendOfferForm.startDate || !sendOfferForm.workLocation.trim() || !sendOfferForm.responseDeadline}
              className="bg-red-700 text-white hover:bg-red-800 border-red-700"
            >
              {sendOfferMutation.isPending ? "Đang gửi..." : "Gửi Offer"}
            </Button>
          </div>
        </div>
      </DialogWrapper>
    </Dialog>
      </div>
    </div>
  );
};

// Pipeline Statistics Dashboard Component
interface PipelineStatsDashboardProps {
  boardData: BoardResponse | undefined;
  onSelectStatus?: (status: RecruitmentStatus | "ALL") => void;
}

const PipelineStatsDashboard: React.FC<PipelineStatsDashboardProps> = ({ boardData, onSelectStatus }) => {
  const [mountedAt] = useState(() => Date.now());
  if (!boardData) return null;

  const columns = boardData.columns;
  const totalApplications = columns.reduce((sum: number, col: { count: number }) => sum + col.count, 0);
  const hiredCount = columns.find((c: { status: string; count: number }) => c.status === "HIRED")?.count || 0;
  const rejectedCount = columns.find((c: { status: string; count: number }) => c.status === "REJECTED")?.count || 0;
  const screeningCount = columns.find((c: { status: string; count: number }) => c.status === "SCREENING")?.count || 0;
  const interviewCount = columns.find((c: { status: string; count: number }) => c.status === "INTERVIEW")?.count || 0;
  const offerCount = columns.find((c: { status: string; count: number }) => c.status === "OFFER")?.count || 0;
  const activeCount = totalApplications - hiredCount - rejectedCount;

  const conversionRate = totalApplications > 0 ? ((hiredCount / totalApplications) * 100).toFixed(1) : "0";
  const rejectionRate = totalApplications > 0 ? ((rejectedCount / totalApplications) * 100).toFixed(1) : "0";

  // Calculate average time to hire (only for HIRED candidates)
  // Note: This is a simplified calculation using current date since we don't have hiredAt
  const hiredCards = columns.find((c: { status: string; items: BoardCard[] }) => c.status === "HIRED")?.items || [];
  const avgTimeToHire = hiredCards.length > 0
    ? hiredCards.reduce((sum: number, card: BoardCard) => {
        const applied = new Date(card.appliedAt).getTime();
        // We don't have hiredAt, so use mounted timestamp as approximation
        return sum + (mountedAt - applied);
      }, 0) / hiredCards.length / (1000 * 60 * 60 * 24)
    : 0;

  const stats: Array<{
    label: string;
    value: string;
    icon: typeof Users;
    color: string;
    trend: string;
    trendColor: string;
    tooltip?: string;
    filterStatus?: RecruitmentStatus | "ALL";
  }> = [
    {
      label: "Tổng ứng tuyển",
      value: totalApplications.toString(),
      icon: Users,
      color: "bg-blue-100 text-blue-600",
      trend: `${activeCount} đang xử lý`,
      trendColor: "text-blue-600",
      filterStatus: "ALL",
    },
    {
      label: "Đang sàng lọc",
      value: screeningCount.toString(),
      icon: Search,
      color: "bg-amber-100 text-amber-600",
      trend: `${screeningCount > 0 ? "Cần xử lý" : "Trống"}`,
      trendColor: "text-amber-600",
      filterStatus: "SCREENING",
    },
    {
      label: "Đang phỏng vấn",
      value: interviewCount.toString(),
      icon: Calendar,
      color: "bg-purple-100 text-purple-600",
      trend: `${interviewCount > 0 ? "Đang diễn ra" : "Trống"}`,
      trendColor: "text-purple-600",
      filterStatus: "INTERVIEW",
    },
    {
      label: "Chờ offer",
      value: offerCount.toString(),
      icon: Gift,
      color: "bg-emerald-100 text-emerald-600",
      trend: `${offerCount > 0 ? "Sắp ký" : "Trống"}`,
      trendColor: "text-emerald-600",
      filterStatus: "OFFER",
    },
    {
      label: "Đã tuyển",
      value: hiredCount.toString(),
      icon: CheckCircle,
      color: "bg-teal-100 text-teal-600",
      trend: `${conversionRate}% tỷ lệ chuyển đổi`,
      trendColor: "text-teal-600",
      filterStatus: "HIRED",
    },
    {
      label: "Không đạt",
      value: rejectedCount.toString(),
      icon: X,
      color: "bg-rose-100 text-rose-600",
      trend: `${rejectionRate}% tỷ lệ loại`,
      trendColor: "text-rose-600",
      filterStatus: "REJECTED",
    },
    {
      label: "Thời gian TB",
      value: hiredCount > 0 ? `${avgTimeToHire.toFixed(1)} ngày` : "—",
      icon: Clock,
      color: "bg-indigo-100 text-indigo-600",
      trend: hiredCount > 0 ? "Tuyển dụng (ước tính)" : "Chưa có dữ liệu",
      trendColor: "text-indigo-600",
      tooltip: "Thời gian trung bình từ nộp đơn đến tuyển dụng (ước tính dựa trên ngày hiện tại vì chưa có hiredAt)",
    },
  ];

  return (
    <div className="mb-4 grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-3 flex-shrink-0">
      {stats.map((stat) => (
        <Card
          key={stat.label}
          className={cn(
            "p-3 hover:shadow-md transition-shadow border-border relative group",
            stat.filterStatus && "cursor-pointer"
          )}
          onClick={() => {
            if (stat.filterStatus && onSelectStatus) {
              onSelectStatus(stat.filterStatus);
            }
          }}
        >
          <div className="flex items-start justify-between gap-2">
            <div className="flex-1 min-w-0">
              <p className="text-[10px] font-medium text-muted uppercase tracking-wider mb-1">
                {stat.label}
                {stat.tooltip && (
                  <span className="ml-1 inline-flex items-center justify-center w-4 h-4 text-[9px] text-slate-400 hover:text-muted bg-slate-100 rounded-full cursor-help transition-colors"
                    title={stat.tooltip}
                  >
                    <Info className="h-3 w-3" />
                  </span>
                )}
              </p>
              <p className="text-2xl font-bold text-foreground">{stat.value}</p>
              <p className={`text-[10px] ${stat.trendColor} mt-1`}>{stat.trend}</p>
            </div>
            <div className={cn("p-2 rounded-lg shrink-0", stat.color)}>
              {React.createElement(stat.icon, { className: "h-5 w-5" })}
            </div>
          </div>
        </Card>
      ))}
    </div>
  );
};