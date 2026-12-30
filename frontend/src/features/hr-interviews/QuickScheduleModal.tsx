import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertCircle, Calendar, CalendarPlus } from "lucide-react";
import { toast } from "sonner";
import { interviewsApi } from "@/api/endpoints/interviews.api";
import type { JobListItem } from "@/api/endpoints/hrJobs.api";
import {
  recruitmentApi,
  type InterviewRoundSummary,
  type RecruitmentStaffSummary,
} from "@/api/endpoints/recruitment.api";
import { Button } from "@/components/common/Button";
import { Input } from "@/components/common/Input";
import { Modal } from "@/components/common/Modal";
import { Skeleton } from "@/components/feedback/Skeleton";
import { SlotDraftListEditor } from "./SlotDraftListEditor";
import { ResponseDeadlineSelector } from "./ResponseDeadlineSelector";
import { useAuthStore } from "@/store/useAuthStore";
import {
  type ResponseDeadlineMode,
  type SlotDraft,
  createSlotDraftForDate,
  resolveResponseDeadlineIso,
  toLocalDateTimeInput,
  validateAndBuildSlotInputs,
} from "./interviewCalendarUtils";
import { shouldToastInCatch } from "@/utils/jobSafety";

interface QuickScheduleModalProps {
  isOpen: boolean;
  initialDate?: Date | null;
  jobsById: Map<string, JobListItem>;
  onClose: () => void;
}

const SCHEDULABLE_STATUSES = new Set(["INTERVIEW", "SCREENING", "SUBMITTED"]);

export function QuickScheduleModal({
  isOpen,
  initialDate,
  jobsById,
  onClose,
}: QuickScheduleModalProps) {
  const formKey = isOpen ? `open-${initialDate ? initialDate.getTime() : "default"}` : "closed";

  return (
    <QuickScheduleModalBody
      key={formKey}
      isOpen={isOpen}
      initialDate={initialDate}
      jobsById={jobsById}
      onClose={onClose}
    />
  );
}

function QuickScheduleModalBody({
  isOpen,
  initialDate,
  jobsById,
  onClose,
}: QuickScheduleModalProps) {
  const queryClient = useQueryClient();
  const currentUserEmail = useAuthStore((s) => s.user?.email ?? "");
  const minDateTime = useMemo(() => toLocalDateTimeInput(), []);
  const initialPreset = useMemo(() => createSlotDraftForDate(initialDate), [initialDate]);

  const [selectedAppId, setSelectedAppId] = useState("");
  const [roundChoice, setRoundChoice] = useState<string>("");
  const [customRoundName, setCustomRoundName] = useState<string | null>(null);
  const [interviewerEmail, setInterviewerEmail] = useState(currentUserEmail);
  const [slotDrafts, setSlotDrafts] = useState<SlotDraft[]>(() => [initialPreset.draft]);
  const [deadlineMode, setDeadlineMode] = useState<ResponseDeadlineMode>("NONE");
  const [customDeadline, setCustomDeadline] = useState("");

  // Fetch HR applications suitable for scheduling
  const { data: schedulableApps = [], isLoading: appsLoading } = useQuery({
    queryKey: ["hrSchedulableApplications"],
    enabled: isOpen,
    queryFn: async () => {
      const [interviewRes, screeningRes, allRes] = await Promise.all([
        recruitmentApi.listForHr({ status: "INTERVIEW", page: 0 }),
        recruitmentApi.listForHr({ status: "SCREENING", page: 0 }),
        recruitmentApi.listForHr({ page: 0 }),
      ]);
      const combined = new Map<string, RecruitmentStaffSummary>();
      for (const list of [
        interviewRes.data?.content ?? [],
        screeningRes.data?.content ?? [],
        allRes.data?.content ?? [],
      ]) {
        for (const item of list) {
          if (
            SCHEDULABLE_STATUSES.has(item.status) &&
            (item.jobStatus ?? jobsById.get(item.jobId)?.status) !== "CLOSED" &&
            !combined.has(item.id)
          ) {
            combined.set(item.id, item);
          }
        }
      }
      return Array.from(combined.values());
    },
  });

  const effectiveAppId =
    selectedAppId && schedulableApps.some((a) => a.id === selectedAppId)
      ? selectedAppId
      : schedulableApps[0]?.id ?? "";

  const selectedApp = useMemo(
    () => schedulableApps.find((a) => a.id === effectiveAppId) ?? null,
    [schedulableApps, effectiveAppId]
  );

  // Fetch rounds for the selected application
  const {
    data: detailRes,
    isLoading: detailLoading,
    isError: detailError,
    error: detailErrObj,
  } = useQuery({
    queryKey: ["recruitment", effectiveAppId],
    enabled: isOpen && Boolean(effectiveAppId),
    queryFn: () => recruitmentApi.getReviewDetails(effectiveAppId),
  });

  const existingRounds: InterviewRoundSummary[] = useMemo(
    () => detailRes?.data?.rounds ?? [],
    [detailRes?.data?.rounds]
  );

  const openRounds = useMemo(
    () =>
      existingRounds.filter(
        (r) => r.result === "PENDING" && r.schedule?.status !== "SCHEDULED"
      ),
    [existingRounds]
  );

  const effectiveRoundMode =
    roundChoice === "new"
      ? "new"
      : openRounds.some((r) => r.id === roundChoice)
      ? roundChoice
      : openRounds[0]?.id ?? "new";

  const defaultNewRoundName = `Vòng ${existingRounds.length + 1} - Kỹ thuật`;
  const effectiveNewRoundName = customRoundName ?? defaultNewRoundName;

  const submitMutation = useMutation({
    mutationFn: async () => {
      if (!selectedApp) {
        throw new Error("Vui lòng chọn đơn ứng tuyển");
      }
      const validation = validateAndBuildSlotInputs(slotDrafts);
      if (validation.error || !validation.slots) {
        throw new Error(validation.error || "Khung giờ không hợp lệ");
      }
      const deadlineCheck = resolveResponseDeadlineIso(deadlineMode, customDeadline);
      if (deadlineCheck.error) {
        throw new Error(deadlineCheck.error);
      }

      if (selectedApp.status === "SUBMITTED") {
        await recruitmentApi.transitionStatus(selectedApp.id, {
          toStatus: "SCREENING",
          note: "Chuyển sang sàng lọc trước khi đặt lịch phỏng vấn",
        });
        await recruitmentApi.transitionStatus(selectedApp.id, {
          toStatus: "INTERVIEW",
          note: "Chuyển sang phỏng vấn để gửi khung giờ cho ứng viên",
        });
      } else if (selectedApp.status === "SCREENING") {
        await recruitmentApi.transitionStatus(selectedApp.id, {
          toStatus: "INTERVIEW",
          note: "Chuyển sang phỏng vấn để gửi khung giờ cho ứng viên",
        });
      }

      let targetRoundId = effectiveRoundMode;
      if (effectiveRoundMode === "new") {
        const trimmedName = effectiveNewRoundName.trim();
        if (!trimmedName) {
          throw new Error("Vui lòng nhập tên vòng phỏng vấn");
        }
        const roundRes = await recruitmentApi.createRound(selectedApp.id, {
          name: trimmedName,
          interviewerEmail: interviewerEmail.trim() || undefined,
        });
        targetRoundId = roundRes.data.id;
      }

      await interviewsApi.proposeSlots(
        targetRoundId,
        validation.slots,
        deadlineCheck.responseDeadline
      );
      return selectedApp.id;
    },
    onSuccess: (appId) => {
      toast.success("Đã gửi đề xuất khung giờ phỏng vấn tới ứng viên!");
      queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
      queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
      queryClient.invalidateQueries({ queryKey: ["hrSchedulableApplications"] });
      queryClient.invalidateQueries({ queryKey: ["recruitment", appId] });
      onClose();
    },
    onError: (err: any) => {
      if (shouldToastInCatch(err)) {
        toast.error(
        err?.response?.data?.message ||
          err?.message ||
          "Không thể tạo lịch phỏng vấn"
      );
      }
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    submitMutation.mutate();
  };

  const selectedDateLabel = initialDate
    ? initialDate.toLocaleDateString("vi-VN", {
        weekday: "long",
        day: "2-digit",
        month: "2-digit",
        year: "numeric",
      })
    : null;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Thêm lịch phỏng vấn mới"
      description="Chọn ứng viên, vòng phỏng vấn và đề xuất 1–5 khung giờ trong tương lai để ứng viên chốt lịch & tự tạo phòng Rikkei Meet."
      size="lg"
      footer={
        <>
          <Button variant="outline" size="sm" onClick={onClose}>
            Hủy
          </Button>
          <Button
            variant="primary"
            size="sm"
            type="submit"
            form="quick-schedule-form"
            isLoading={submitMutation.isPending}
            disabled={!selectedApp || appsLoading || detailLoading || detailError || submitMutation.isPending}
            leftIcon={<CalendarPlus className="h-3.5 w-3.5" />}
          >
            Tạo & Gửi khung giờ
          </Button>
        </>
      }
    >
      {appsLoading ? (
        <div className="space-y-3 py-2">
          <Skeleton className="h-11 rounded-lg" />
          <Skeleton className="h-24 rounded-lg" />
        </div>
      ) : schedulableApps.length === 0 ? (
        <div className="py-8 text-center space-y-2">
          <AlertCircle className="h-10 w-10 text-muted/60 mx-auto" />
          <p className="text-sm font-semibold text-foreground">
            Chưa có đơn ứng tuyển phù hợp để đặt lịch
          </p>
          <p className="text-xs text-muted max-w-md mx-auto">
            Cần có ít nhất 1 đơn ứng tuyển ở trạng thái Mới nộp, Sàng lọc hoặc Đang phỏng vấn trong danh sách bên dưới.
          </p>
        </div>
      ) : (
        <form id="quick-schedule-form" onSubmit={handleSubmit} className="space-y-4">
          {selectedDateLabel && (
            <div
              className={`flex items-center gap-2 rounded-xl border px-3 py-2 text-xs ${
                initialPreset.adjustedFromPast
                  ? "border-amber-200 bg-amber-50 text-amber-800"
                  : "border-primary/25 bg-primary-light/60 text-primary"
              }`}
            >
              <Calendar className="h-4 w-4 shrink-0" />
              <span>
                {initialPreset.adjustedFromPast ? (
                  <>
                    Ngày <strong className="capitalize">{selectedDateLabel}</strong> đã qua — hệ thống đã tự gợi ý khung giờ hợp lệ tiếp theo trong tương lai.
                  </>
                ) : (
                  <>
                    Đang đặt lịch cho <strong className="capitalize">{selectedDateLabel}</strong> — khung giờ đầu đã được điền sẵn.
                  </>
                )}
              </span>
            </div>
          )}

          {/* 1. Chọn đơn ứng tuyển */}
          <div>
            <label className="block text-xs font-semibold text-foreground mb-1.5">
              1. Chọn ứng viên & vị trí ứng tuyển <span className="text-danger">*</span>
            </label>
            <select
              value={effectiveAppId}
              onChange={(e) => {
                setSelectedAppId(e.target.value);
                setRoundChoice("");
                setCustomRoundName(null);
              }}
              className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              {schedulableApps.map((app) => {
                const jobTitle = jobsById.get(app.jobId)?.title || `Job #${app.jobId.substring(0, 8)}`;
                return (
                  <option key={app.id} value={app.id}>
                    {app.candidateEmail || `Ứng viên #${app.candidateId.substring(0, 8)}`} — {jobTitle} [{app.status}]
                  </option>
                );
              })}
            </select>

            {selectedApp && selectedApp.status !== "INTERVIEW" && (
              <p className="mt-1.5 text-[11px] text-amber-700 bg-amber-50 border border-amber-200 rounded-lg px-2.5 py-1.5">
                Đơn hiện ở trạng thái <strong>{selectedApp.status}</strong> — hệ thống sẽ tự động chuyển sang <strong>INTERVIEW</strong> khi bạn gửi khung giờ.
              </p>
            )}
          </div>

          {/* 2. Chọn vòng hoặc tạo vòng mới */}
          <div className="space-y-3">
            <label className="block text-xs font-semibold text-foreground">
              2. Vòng phỏng vấn <span className="text-danger">*</span>
            </label>

            {detailLoading ? (
              <Skeleton className="h-10 rounded-lg" />
            ) : detailError ? (
              <div className="rounded-lg border border-danger/30 bg-danger/5 px-3 py-2 text-xs text-danger">
                Không thể tải thông tin vòng phỏng vấn:{" "}
                {(detailErrObj as { response?: { data?: { message?: string } }; message?: string })
                  ?.response?.data?.message ||
                  (detailErrObj as { message?: string })?.message ||
                  "Lỗi kết nối máy chủ"}
              </div>
            ) : (
              <select
                value={effectiveRoundMode}
                onChange={(e) => setRoundChoice(e.target.value)}
                className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
              >
                {openRounds.map((r) => (
                  <option key={r.id} value={r.id}>
                    Dùng vòng hiện có: Vòng {r.roundNo} - {r.name}
                    {r.slots && r.slots.some((s) => s.status === "OPEN")
                      ? ` (đang có ${r.slots.filter((s) => s.status === "OPEN").length} slot mở)`
                      : ""}
                  </option>
                ))}
                <option value="new">+ Tạo vòng phỏng vấn mới (Vòng {existingRounds.length + 1})</option>
              </select>
            )}

            {effectiveRoundMode === "new" && (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 p-3 rounded-xl border border-border bg-slate-50/70">
                <Input
                  label="Tên vòng phỏng vấn *"
                  required
                  placeholder="VD: Vòng 1 - HR, Vòng Kỹ thuật..."
                  value={effectiveNewRoundName}
                  onChange={(e) => setCustomRoundName(e.target.value)}
                />
                <Input
                  label="Email người phỏng vấn"
                  type="email"
                  placeholder="interviewer@company.com"
                  value={interviewerEmail}
                  onChange={(e) => setInterviewerEmail(e.target.value)}
                />
              </div>
            )}
          </div>

          {/* 3. Đề xuất 1-5 khung giờ */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold text-foreground">
              3. Đề xuất khung giờ bắt đầu (1–5 khung) <span className="text-danger">*</span>
            </label>
            <SlotDraftListEditor
              slotDrafts={slotDrafts}
              minDateTime={minDateTime}
              onChange={setSlotDrafts}
            />
          </div>

          <ResponseDeadlineSelector
            mode={deadlineMode}
            customValue={customDeadline}
            minDateTime={minDateTime}
            onModeChange={setDeadlineMode}
            onCustomValueChange={setCustomDeadline}
          />
        </form>
      )}
    </Modal>
  );
}
