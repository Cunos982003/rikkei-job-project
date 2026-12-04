import React, { useState, useEffect, useCallback } from "react";
import { useParams } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { Building2, Briefcase, Users, Download, X } from "lucide-react";
import { cn } from "../../utils/cn";
import { Card, CardContent } from "../../components/ui/card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "../../components/ui/select";
import { Input } from "../../components/common/Input";
import { Textarea } from "../../components/ui/textarea";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "../../components/ui/dialog";
import { createPortal } from "react-dom";
import { KanbanBoard } from "../../components/recruitment/KanbanBoard";
import { BoardSidebar } from "../../components/recruitment/BoardSidebar";
import { boardApi } from "../../api/endpoints/board.api";
import { boardKeys } from "../../api/queryKeys";
import { jobCandidatesApi } from "../../api/endpoints/jobCandidates.api";
import { interviewsApi } from "../../api/endpoints/interviews.api";
import { recruitmentApi } from "../../api/endpoints/recruitment.api";
import { offersApi } from "../../api/endpoints/offers.api";
import { api } from "../../api/client";
import { useAuthStore } from "../../store/useAuthStore";
import type { BoardCard, RecruitmentStatus } from "../../api/endpoints/board.api";
import type { InterviewRoundResult } from "../../api/endpoints/recruitment.api";
import type { JobSummaryItem } from "../../api/endpoints/jobCandidates.api";
import { BOARD_COLUMNS, BOARD_COLUMN_LABELS, BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";
import { toast } from "sonner";

// DialogWrapper with createPortal for proper z-index layering
// Drawer: z-40, Dialog: z-50, Toast: z-60
function DialogWrapper({
  children,
  className = "max-w-lg max-h-[90vh] overflow-y-auto",
  ...props
}: { children: React.ReactNode; className?: string } & React.ComponentPropsWithoutRef<typeof DialogContent>) {
  const content = (
    <DialogContent className={cn("z-[50] fixed inset-0", className)} {...props}>
      {children}
    </DialogContent>
  );
  return createPortal(content, document.body);
}

interface JobSummary {
  id: string;
  title: string;
  status: string;
  shortlistCount: number;
  invitationCount: number;
}

export const RecruitmentBoardPage: React.FC = () => {
  const { user } = useAuthStore();
  const queryClient = useQueryClient();
  const { id: jobIdFromUrl } = useParams<{ id: string }>();
  const isStaff = user?.role === "STAFF";
  const isHR = user?.role === "HR";

  // State
  const [selectedJobId, setSelectedJobId] = useState<string>(jobIdFromUrl || "");
  const [selectedCompanyId, setSelectedCompanyId] = useState<string>("");
  const [selectedCard, setSelectedCard] = useState<BoardCard | null>(null);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [jobs, setJobs] = useState<JobSummary[]>([]);
  const [companies, setCompanies] = useState<Array<{ id: string; name: string }>>([]);

  // Sync selectedJobId with URL param
  useEffect(() => {
    if (jobIdFromUrl && jobIdFromUrl !== selectedJobId) {
      setSelectedJobId(jobIdFromUrl);
      setSelectedCard(null);
      setSidebarOpen(false);
    }
  }, [jobIdFromUrl, selectedJobId]);

  // Fetch board data
  const { data: boardData, isLoading: isLoadingBoard, error: boardError, refetch: refetchBoard } = useQuery({
    queryKey: boardKeys.detail(selectedJobId),
    queryFn: () => boardApi.getBoard(selectedJobId),
    enabled: !!selectedJobId,
    staleTime: 30000,
  });

  // Fetch companies for STAFF
  const { data: companiesData } = useQuery<{ data: { items: Array<{ id: string; companyId: string; companyName: string }> } } | undefined>({
    queryKey: ["companies", "list"],
    queryFn: async () => {
      // For STAFF, use /api/v1/jobs to get all jobs and extract companies
      const response = await api.get<{ data: { items: Array<{ id: string; companyId: string; companyName: string }> } }>("/jobs", {
        params: { size: 100 },
        silentError: true,
      });
      return response.data; // Unwrap the ApiResponse
    },
    enabled: isStaff,
    staleTime: 60000,
  });

  // Fetch jobs for selected company (STAFF) or HR's jobs
  const { data: jobsData } = useQuery<{ data: JobSummaryItem[] } | { data: { items: Array<{ id: string; title: string; status: string }> } } | undefined>({
    queryKey: isStaff ? ["jobs", "company", selectedCompanyId] : ["jobs", "hr"],
    queryFn: async () => {
      if (isStaff && selectedCompanyId) {
        // For STAFF, get jobs for the selected company from /api/v1/jobs
        const response = await api.get<{ data: { items: Array<{ id: string; title: string; status: string }> } }>("/jobs", {
          params: { companyId: selectedCompanyId, size: 100 },
          silentError: true,
        });
        return response.data; // Unwrap the ApiResponse
      }
      // For HR, get job summaries with titles and statuses
      const response = await jobCandidatesApi.getJobSummaries();
      return { data: response.data }; // Wrap in { data: ... } to match STAFF structure
    },
    enabled: isStaff ? !!selectedCompanyId : isHR,
    staleTime: 60000,
  });

  // Handle job selection
  const handleJobSelect = useCallback((jobId: string) => {
    setSelectedJobId(jobId);
    setSelectedCard(null);
    setSidebarOpen(false);
  }, []);

  // Handle card click
  const handleCardClick = useCallback((card: BoardCard) => {
    setSelectedCard(card);
    setSidebarOpen(true);
  }, []);

  // Handle sidebar close
  const handleSidebarClose = useCallback(() => {
    setSidebarOpen(false);
    setSelectedCard(null);
  }, []);

  // Transition status mutation
  const transitionMutation = useMutation({
    mutationFn: ({ applicationId, toStatus, reason }: { applicationId: string; toStatus: RecruitmentStatus; reason?: string }) =>
      boardApi.transitionStatus(applicationId, { toStatus, reason }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      toast.success("Cập nhật trạng thái thành công");
    },
    onError: (error: unknown) => {
      // Extract server error message (axios interceptor doesn't show toast due to silentError: true)
      const err = error as { response?: { data?: { message?: string } }; message?: string; variables?: { toStatus?: RecruitmentStatus } };
      const toStatus = err.variables?.toStatus;
      const fallbackLabel = toStatus ? BOARD_COLUMN_LABELS[toStatus] : "trạng thái mới";
      const errorMessage = err.response?.data?.message
        || err.message
        || `Không thể chuyển sang "${fallbackLabel}"`;
      toast.error(errorMessage);
    },
  });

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

  // Dialog state
  const [scheduleInterviewDialogOpen, setScheduleInterviewDialogOpen] = useState(false);
  const [recordResultDialogOpen, setRecordResultDialogOpen] = useState(false);
  const [sendOfferDialogOpen, setSendOfferDialogOpen] = useState(false);

  // Interview scheduling form state
  const [scheduleForm, setScheduleForm] = useState({
    roundName: "",
    interviewerEmail: "",
    slots: [] as Array<{ startAt: string; endAt: string }>,
  });

  // Record result form state
  const [recordResultForm, setRecordResultForm] = useState({
    roundId: "",
    result: "PENDING" as InterviewRoundResult,
    score: "",
    note: "",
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

  // ===== MUTATIONS =====

  // Create interview round
  const createRoundMutation = useMutation({
    mutationFn: (data: { name: string; interviewerEmail?: string }) =>
      recruitmentApi.createRound(selectedCard!.applicationId, data),
    onSuccess: (response) => {
      const roundId = response.data.id;
      // Now propose slots for this round
      if (scheduleForm.slots.length > 0) {
        proposeSlotsMutation.mutate({ roundId, slots: scheduleForm.slots });
      } else {
        // If no slots, just close dialog and refresh
        queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
        setScheduleInterviewDialogOpen(false);
        handleSidebarClose();
      }
    },
    onError: (error: any) => {
      console.error("Create round error:", error);
    },
  });

  // Propose interview slots
  const proposeSlotsMutation = useMutation({
    mutationFn: ({ roundId, slots }: { roundId: string; slots: Array<{ startAt: string; endAt: string }> }) =>
      interviewsApi.proposeSlots(roundId, slots),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      setScheduleInterviewDialogOpen(false);
      handleSidebarClose();
    },
    onError: (error: any) => {
      console.error("Propose slots error:", error);
    },
  });

  // Record interview result
  const recordResultMutation = useMutation({
    mutationFn: ({ roundId, data }: { roundId: string; data: { result: InterviewRoundResult; score?: number | null; note?: string } }) =>
      recruitmentApi.updateRound(selectedCard!.applicationId, roundId, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      setRecordResultDialogOpen(false);
      handleSidebarClose();
    },
    onError: (error: any) => {
      console.error("Record result error:", error);
    },
  });

  // Send offer
  const sendOfferMutation = useMutation({
    mutationFn: (data: { position: string; salary: number; startDate: string; workLocation: string; responseDeadline: string; note?: string; companyName?: string }) =>
      offersApi.sendOffer(selectedCard!.applicationId, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(selectedJobId) });
      setSendOfferDialogOpen(false);
      handleSidebarClose();
    },
    onError: (error: any) => {
      console.error("Send offer error:", error);
    },
  });

  // Schedule interview - open dialog
  const handleScheduleInterview = useCallback(() => {
    if (!selectedCard) return;
    setScheduleInterviewDialogOpen(true);
    // Reset form
    setScheduleForm({
      roundName: "Vòng phỏng vấn 1",
      interviewerEmail: "",
      slots: [{ startAt: "", endAt: "" }],
    });
  }, [selectedCard]);

  // Record interview result - open dialog
  const handleRecordResult = useCallback(() => {
    if (!selectedCard) return;
    // We need to fetch recruitment details to get available rounds
    // For now, open dialog - the roundId will be selected
    setRecordResultDialogOpen(true);
    setRecordResultForm({
      roundId: "",
      result: "PENDING",
      score: "",
      note: "",
    });
  }, [selectedCard]);

  // Send offer - open dialog
  const handleSendOffer = useCallback(() => {
    if (!selectedCard) return;
    setSendOfferDialogOpen(true);
    // Pre-fill with job title as position
    const job = jobs.find((j) => j.id === selectedJobId);
    setSendOfferForm({
      position: job?.title || "",
      salary: "",
      startDate: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().split("T")[0], // 1 week from now
      workLocation: "Hà Nội / Remote",
      responseDeadline: new Date(Date.now() + 14 * 24 * 60 * 60 * 1000).toISOString().split("T")[0], // 2 weeks from now
      note: "",
      companyName: "",
    });
  }, [selectedCard, selectedJobId, jobs]);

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

  // Find card's status from board data
  const getCardStatus = (card: BoardCard): RecruitmentStatus | null => {
    if (!boardData?.data) return null;
    const column = boardData.data.columns.find((col) =>
      col.items.some((item) => item.applicationId === card.applicationId)
    );
    return column?.status as RecruitmentStatus ?? null;
  };

  const cardStatus = selectedCard ? getCardStatus(selectedCard) : null;
  const availableTransitions = cardStatus ? validTransitions[cardStatus] ?? [] : [];

  // Load data on mount
  useEffect(() => {
    if (!jobsData?.data) return;

    if (isHR && Array.isArray(jobsData.data)) {
      // HR path: jobsData.data is JobSummaryItem[]
      const hrJobs = jobsData.data.map((j: any) => ({
        id: j.id,
        title: j.title || "Unknown",
        status: j.status,
        shortlistCount: j.shortlistCount,
        invitationCount: j.invitationCount,
      }));
      setJobs(hrJobs);
      if (hrJobs.length > 0 && !selectedJobId) {
        setSelectedJobId(hrJobs[0].id);
      }
    } else if (isStaff && 'items' in jobsData.data) {
      // STAFF path: jobsData.data has items property
      const staffJobs = jobsData.data.items.map((j: any) => ({
        id: j.id,
        title: j.title || "Unknown",
        status: j.status,
        shortlistCount: 0,
        invitationCount: 0,
      }));
      setJobs(staffJobs);
      if (staffJobs.length > 0 && !selectedJobId) {
        setSelectedJobId(staffJobs[0].id);
      }
    }
  }, [jobsData, isHR, isStaff, selectedJobId]);

  useEffect(() => {
    if (!companiesData?.data?.items) return;

    // Extract unique companies from job list
    const companyMap = new Map<string, string>();
    companiesData.data.items.forEach((job: any) => {
      if (job.companyName && job.companyId) {
        companyMap.set(job.companyId, job.companyName);
      }
    });
    const companyList = Array.from(companyMap.entries()).map(([id, name]) => ({ id, name }));
    setCompanies(companyList);
    if (companyList.length > 0 && !selectedCompanyId) {
      setSelectedCompanyId(companyList[0].id);
    }
  }, [companiesData, selectedCompanyId]);

  // Render header actions based on role
  const renderHeaderActions = () => {
    if (isStaff) {
      return (
        <div className="flex items-center gap-2">
          <Select value={selectedCompanyId} onValueChange={setSelectedCompanyId}>
            <SelectTrigger className="w-[250px]">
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
          <Select value={selectedJobId} onValueChange={handleJobSelect} disabled={!selectedCompanyId}>
            <SelectTrigger className="w-[300px]">
              <SelectValue placeholder="Chọn tin tuyển dụng..." />
            </SelectTrigger>
            <SelectContent>
              {jobs.map((job) => (
                <SelectItem key={job.id} value={job.id}>
                  {job.title} ({BOARD_COLUMN_LABELS[job.status as RecruitmentStatus] || job.status})
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      );
    }

    if (isHR) {
      return (
        <div className="flex items-center gap-2">
          <Select value={selectedJobId} onValueChange={handleJobSelect}>
            <SelectTrigger className="w-[350px]">
              <SelectValue placeholder="Chọn tin tuyển dụng..." />
            </SelectTrigger>
            <SelectContent>
              {jobs.map((job) => (
                <SelectItem key={job.id} value={job.id}>
                  {job.title} <Badge variant="outline" size="sm" className="ml-2">
                    {BOARD_COLUMN_LABELS[job.status as RecruitmentStatus] || job.status}
                  </Badge>
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      );
    }

    return null;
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
    <div className="flex-1 flex flex-col h-[calc(100vh-120px)] min-h-[700px]">
      {/* Header */}
      <div className="flex items-center justify-between mb-4 flex-shrink-0">
        <div className="flex items-center gap-4">
          <div className="flex items-center gap-2">
            <Briefcase className="h-5 w-5 text-primary" />
            <div>
              <h1 className="text-xl font-bold text-foreground">Bảng Kanban Tuyển Dụng</h1>
              <p className="text-sm text-muted">
                {jobs.find((j) => j.id === selectedJobId)?.title || "Tin tuyển dụng"}
              </p>
            </div>
          </div>
          {isStaff && selectedCompanyId && (
            <Badge variant="outline" size="sm">
              <Building2 className="h-3 w-3 mr-1" />
              {companies.find((c) => c.id === selectedCompanyId)?.name || "Công ty"}
            </Badge>
          )}
        </div>

        <div className="flex items-center gap-2">
          {renderHeaderActions()}
          <Button variant="outline" size="sm">
            <Download className="h-4 w-4 mr-1" />
            Xuất báo cáo
          </Button>
        </div>
      </div>

      {/* Stats Bar */}
      <Card className="mb-4">
        <CardContent className="p-3">
          <div className="flex flex-wrap gap-2">
            {BOARD_COLUMNS.map((status) => {
              const column = boardData?.data?.columns.find((c) => c.status === status);
              const count = column?.count ?? 0;
              return (
                <Badge
                  key={status}
                  variant="outline"
                  className={cn("gap-1", BOARD_COLUMN_COLORS[status])}
                >
                  <span className="font-medium">{count}</span>
                  <span>{BOARD_COLUMN_LABELS[status]}</span>
                </Badge>
              );
            })}
            <Badge variant="outline" className="ml-auto">
              <Users className="h-3 w-3 mr-1" />
              Tổng: {boardData?.data?.columns.reduce((sum, c) => sum + c.count, 0) || 0}
            </Badge>
          </div>
        </CardContent>
      </Card>

      {/* Main Content */}
      <div className="flex-1 flex flex-row gap-4 min-h-0">
        {/* Kanban Board */}
        <div className="flex-1 min-w-0">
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
          ) : (
            <KanbanBoard
              boardData={boardData?.data!}
              isReadOnly={isStaff}
              onCardClick={handleCardClick}
              selectedJobId={selectedJobId}
            />
          )}
        </div>

        {/* Right Sidebar */}
        {sidebarOpen && selectedCard && (
          <BoardSidebar
            card={selectedCard}
            status={cardStatus!}
            isOpen={sidebarOpen}
            onClose={handleSidebarClose}
            isReadOnly={isStaff}
            availableTransitions={availableTransitions}
            onTransition={handleQuickTransition}
            onScheduleInterview={handleScheduleInterview}
            onRecordResult={handleRecordResult}
            onSendOffer={handleSendOffer}
            transitionMutation={transitionMutation}
          />
        )}

        {/* Schedule Interview Dialog */}
        <Dialog open={scheduleInterviewDialogOpen} onOpenChange={setScheduleInterviewDialogOpen}>
      <DialogWrapper className="max-w-2xl max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Đặt lịch phỏng vấn</DialogTitle>
        </DialogHeader>
        <div className="p-4 space-y-4">
          <div className="space-y-2">
            <Input
              label="Tên vòng phỏng vấn"
              id="roundName"
              value={scheduleForm.roundName}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setScheduleForm({ ...scheduleForm, roundName: e.target.value })}
              placeholder="Ví dụ: Vòng phỏng vấn 1, Technical Interview, HR Interview..."
            />
          </div>
          <div className="space-y-2">
            <Input
              label="Email người phỏng vấn"
              id="interviewerEmail"
              type="email"
              value={scheduleForm.interviewerEmail}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setScheduleForm({ ...scheduleForm, interviewerEmail: e.target.value })}
              placeholder="interviewer@company.com"
            />
          </div>
          <div className="space-y-2">
            <h4 className="text-sm font-medium text-foreground">Khung giờ phỏng vấn</h4>
            <div className="space-y-2">
              {scheduleForm.slots.map((slot, index) => (
                <div key={index} className="flex gap-2 items-center">
                  <Input
                    type="datetime-local"
                    value={slot.startAt}
                    onChange={(e: React.ChangeEvent<HTMLInputElement>) => {
                      const newSlots = [...scheduleForm.slots];
                      newSlots[index] = { ...newSlots[index], startAt: e.target.value };
                      setScheduleForm({ ...scheduleForm, slots: newSlots });
                    }}
                    placeholder="Bắt đầu"
                    className="flex-1"
                  />
                  <span className="text-muted">đến</span>
                  <Input
                    type="datetime-local"
                    value={slot.endAt}
                    onChange={(e: React.ChangeEvent<HTMLInputElement>) => {
                      const newSlots = [...scheduleForm.slots];
                      newSlots[index] = { ...newSlots[index], endAt: e.target.value };
                      setScheduleForm({ ...scheduleForm, slots: newSlots });
                    }}
                    placeholder="Kết thúc"
                    className="flex-1"
                  />
                  {scheduleForm.slots.length > 1 && (
                    <Button type="button" variant="ghost" size="sm" onClick={() => {
                      const newSlots = scheduleForm.slots.filter((_, i) => i !== index);
                      setScheduleForm({ ...scheduleForm, slots: newSlots });
                    }}>
                      <X className="h-4 w-4" />
                    </Button>
                  )}
                </div>
              ))}
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => setScheduleForm({ ...scheduleForm, slots: [...scheduleForm.slots, { startAt: "", endAt: "" }] })}
              >
                + Thêm khung giờ
              </Button>
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-4 border-t">
            <Button variant="ghost" onClick={() => setScheduleInterviewDialogOpen(false)}>
              Hủy
            </Button>
            <Button
              onClick={() => {
                if (!selectedCard) return;
                createRoundMutation.mutate({
                  name: scheduleForm.roundName,
                  interviewerEmail: scheduleForm.interviewerEmail || undefined,
                });
              }}
              disabled={createRoundMutation.isPending || proposeSlotsMutation.isPending || !scheduleForm.roundName || scheduleForm.slots.some(s => !s.startAt || !s.endAt)}
            >
              {createRoundMutation.isPending || proposeSlotsMutation.isPending ? "Đang xử lý..." : "Tạo lịch phỏng vấn"}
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
        <div className="p-4 space-y-4">
          <div className="space-y-2">
            <h4 className="text-sm font-medium text-foreground">Vòng phỏng vấn</h4>
            <Select value={recordResultForm.roundId} onValueChange={(v) => setRecordResultForm({ ...recordResultForm, roundId: v })}>
              <SelectTrigger>
                <SelectValue placeholder="Chọn vòng phỏng vấn" />
              </SelectTrigger>
              <SelectContent>
                {/* We need to fetch rounds for this recruitment - for now show placeholder */}
                <SelectItem value="">Chọn vòng phỏng vấn...</SelectItem>
              </SelectContent>
            </Select>
            <p className="text-xs text-muted">Tải danh sách vòng phỏng vấn từ API...</p>
          </div>
          <div className="space-y-2">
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
          <div className="space-y-2">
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
          <div className="space-y-2">
            <Textarea
              label="Ghi chú"
              id="note"
              value={recordResultForm.note}
              onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) => setRecordResultForm({ ...recordResultForm, note: e.target.value })}
              placeholder="Nhận xét thêm về ứng viên..."
              rows={3}
            />
          </div>
          <div className="flex justify-end gap-2 pt-4 border-t">
            <Button variant="ghost" onClick={() => setRecordResultDialogOpen(false)}>
              Hủy
            </Button>
            <Button
              onClick={() => {
                if (!selectedCard || !recordResultForm.roundId) return;
                recordResultMutation.mutate({
                  roundId: recordResultForm.roundId,
                  data: {
                    result: recordResultForm.result,
                    score: recordResultForm.score ? parseInt(recordResultForm.score) : null,
                    note: recordResultForm.note || undefined,
                  },
                });
              }}
              disabled={recordResultMutation.isPending || !recordResultForm.roundId}
            >
              {recordResultMutation.isPending ? "Đang lưu..." : "Lưu kết quả"}
            </Button>
          </div>
        </div>
      </DialogWrapper>
    </Dialog>

    {/* Send Offer Dialog */}
    <Dialog open={sendOfferDialogOpen} onOpenChange={setSendOfferDialogOpen}>
      <DialogWrapper className="max-w-lg max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Gửi Offer</DialogTitle>
        </DialogHeader>
        <div className="p-4 space-y-4">
          <div className="space-y-2">
            <Input
              label="Vị trí"
              id="position"
              value={sendOfferForm.position}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, position: e.target.value })}
              placeholder="Ví dụ: Senior Java Developer"
            />
          </div>
          <div className="space-y-2">
            <Input
              label="Mức lương (VNĐ/tháng)"
              id="salary"
              type="number"
              min={0}
              value={sendOfferForm.salary}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, salary: e.target.value })}
              placeholder="Ví dụ: 30000000"
            />
          </div>
          <div className="space-y-2">
            <Input
              label="Ngày bắt đầu làm"
              id="startDate"
              type="date"
              value={sendOfferForm.startDate}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, startDate: e.target.value })}
            />
          </div>
          <div className="space-y-2">
            <Input
              label="Địa điểm làm việc"
              id="workLocation"
              value={sendOfferForm.workLocation}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, workLocation: e.target.value })}
              placeholder="Ví dụ: Hà Nội / Remote / TP.HCM"
            />
          </div>
          <div className="space-y-2">
            <Input
              label="Hạn phản hồi"
              id="responseDeadline"
              type="date"
              value={sendOfferForm.responseDeadline}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, responseDeadline: e.target.value })}
            />
          </div>
          <div className="space-y-2">
            <Input
              label="Tên công ty (ghi đè nếu khác)"
              id="companyName"
              value={sendOfferForm.companyName}
              onChange={(e: React.ChangeEvent<HTMLInputElement>) => setSendOfferForm({ ...sendOfferForm, companyName: e.target.value })}
              placeholder="Để trống nếu dùng tên công ty mặc định"
            />
          </div>
          <div className="space-y-2">
            <Textarea
              label="Ghi chú thêm"
              id="offerNote"
              value={sendOfferForm.note}
              onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) => setSendOfferForm({ ...sendOfferForm, note: e.target.value })}
              placeholder="Thông tin bổ sung cho offer..."
              rows={3}
            />
          </div>
          <div className="flex justify-end gap-2 pt-4 border-t">
            <Button variant="ghost" onClick={() => setSendOfferDialogOpen(false)}>
              Hủy
            </Button>
            <Button
              onClick={() => {
                if (!selectedCard) return;
                sendOfferMutation.mutate({
                  position: sendOfferForm.position,
                  salary: parseInt(sendOfferForm.salary) || 0,
                  startDate: sendOfferForm.startDate,
                  workLocation: sendOfferForm.workLocation,
                  responseDeadline: sendOfferForm.responseDeadline,
                  note: sendOfferForm.note || undefined,
                  companyName: sendOfferForm.companyName || undefined,
                });
              }}
              disabled={sendOfferMutation.isPending || !sendOfferForm.position || !sendOfferForm.salary}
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