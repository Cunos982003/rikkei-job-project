import { useState, useMemo, useCallback, type SetStateAction } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  Building2,
  FileText,
  Layers,
  Loader2,
  Lock,
  Send,
  ShieldCheck,
} from "lucide-react";
import { toast } from "sonner";
import {
  internalProposalsApi,
  type CandidateLookupDto,
  type ProposalResponse,
} from "../../api/endpoints/internalProposals.api";
import { type EvaluationTemplateResponse } from "../../api/endpoints/evaluation.api";
import { InternalInternshipSetupCard } from "../../components/ioc/InternalInternshipSetupCard";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Card, CardHeader, CardTitle, CardContent } from "../../components/common/Card";
import { JobSkillPicker, type SelectedSkillItem } from "../../components/hr/JobSkillPicker";
import { toCanonicalSkillCode } from "../../utils/skillUtils";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { useSmartBack } from "../../hooks/useSmartBack";
import { cn } from "../../utils/cn";

function toLocalDateInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function getDefaultDeadline(): string {
  const d = new Date();
  d.setDate(d.getDate() + 30);
  return toLocalDateInput(d);
}

function parseOptionalNumber(value: unknown): number | undefined {
  if (value === "" || value === null || value === undefined) return undefined;
  const num = typeof value === "number" ? value : Number(String(value).trim());
  return Number.isNaN(num) ? undefined : num;
}

// Zod validation cho các trường JD (bắt buộc chỉ kiểm tra khi bật tùy chọn pre-fill JD)
const staffProposalSchema = z
  .object({
    title: z.string().trim().max(255, "Tiêu đề không được vượt quá 255 ký tự").optional(),
    position: z.string().trim().max(255, "Vị trí không được vượt quá 255 ký tự").optional(),
    level: z.enum(["INTERN", "FRESHER", "JUNIOR", "MIDDLE", "SENIOR"] as const).optional(),
    quantity: z
      .number({ message: "Số lượng tuyển phải là số" })
      .int("Số lượng phải là số nguyên")
      .min(1, "Số lượng tuyển phải lớn hơn hoặc bằng 1")
      .optional(),
    city: z.string().optional(),
    address: z.string().optional(),
    workMode: z.enum(["ONSITE", "REMOTE", "HYBRID"] as const).optional(),
    salaryMin: z.number({ message: "Mức lương tối thiểu phải là số" }).min(0, "Mức lương tối thiểu không được âm").optional().nullable(),
    salaryMax: z.number({ message: "Mức lương tối đa phải là số" }).min(0, "Mức lương tối đa không được âm").optional().nullable(),
    deadline: z
      .string()
      .optional()
      .refine((val) => {
        if (!val) return true;
        return val >= toLocalDateInput(new Date());
      }, "Hạn nộp hồ sơ phải từ hôm nay trở đi"),
    description: z.string().optional(),
    requirements: z.string().optional(),
    benefits: z.string().optional(),
    message: z.string().max(2000, "Lời nhắn tối đa 2000 ký tự").optional(),
  })
  .refine(
    (data) => {
      if (
        data.salaryMin != null &&
        data.salaryMax != null &&
        !Number.isNaN(data.salaryMin) &&
        !Number.isNaN(data.salaryMax)
      ) {
        return data.salaryMin <= data.salaryMax;
      }
      return true;
    },
    {
      message: "Lương tối thiểu không được lớn hơn lương tối đa",
      path: ["salaryMin"],
    }
  );

type StaffProposalFormValues = z.infer<typeof staffProposalSchema>;

interface CustomFieldErrors {
  company?: string;
  targetHr?: string;
  batch?: string;
  mentor?: string;
  candidates?: string;
}

export function StaffProposePrivateJdPage() {
  const { id: proposalId } = useParams<{ id?: string }>();
  const isEditingProposal = Boolean(proposalId);

  const { data: existingProposal, isLoading: loadingProposal } = useQuery({
    queryKey: ["internal-proposal-detail", proposalId],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(proposalId!)).data ?? null,
    enabled: isEditingProposal,
    staleTime: 0,
    refetchOnMount: "always",
  });

  if (isEditingProposal && loadingProposal) {
    return (
      <div className="mx-auto max-w-5xl py-16 text-center text-sm text-muted flex items-center justify-center gap-2">
        <Loader2 className="h-4 w-4 animate-spin" /> Đang tải thông tin đề xuất để chỉnh sửa...
      </div>
    );
  }

  if (isEditingProposal && !existingProposal) {
    return (
      <div className="mx-auto max-w-5xl py-16 text-center text-sm text-danger">
        Không tìm thấy đề xuất thực tập nội bộ.
      </div>
    );
  }

  const proposalEditorKey = existingProposal
    ? `${existingProposal.id}|${existingProposal.revisionCount ?? 0}|${existingProposal.updatedAt ?? ""}`
    : "new";

  return (
    <StaffProposalEditorForm
      key={proposalEditorKey}
      initialProposal={existingProposal ?? undefined}
    />
  );
}

function StaffProposalEditorForm({
  initialProposal,
}: {
  initialProposal?: ProposalResponse;
}) {
  const navigate = useNavigate();
  const handleBack = useSmartBack("/staff/internal-proposals");
  const queryClient = useQueryClient();
  const isEditing = Boolean(initialProposal);
  const initialDraft = initialProposal?.jdDraft;
  const isEditableTurn =
    !isEditing ||
    ((initialProposal?.status === "PENDING" || initialProposal?.status === "IN_DISCUSSION") &&
      initialProposal?.awaitingParty === "STAFF" &&
      !initialProposal?.createdJobId);

  const [companyId, setCompanyId] = useState(initialProposal?.companyId || "");
  const [targetHrId, setTargetHrId] = useState(initialProposal?.targetHrId || "");
  const [selectedBatchId, setSelectedBatchId] = useState(initialProposal?.iocBatchId || "");
  const [iocBatchName, setIocBatchName] = useState(
    initialProposal?.iocBatchName || initialProposal?.iocBatchId || ""
  );
  const [iocBatchDurationWeeks, setIocBatchDurationWeeks] = useState<number | undefined>(
    initialProposal?.durationWeeks ?? undefined
  );
  const [assignedMentorId, setAssignedMentorId] = useState(initialProposal?.mentorId || "");
  const [selectedTemplateId, setSelectedTemplateId] = useState(
    initialProposal?.evaluationTemplateId || ""
  );
  const [selectedTemplateName, setSelectedTemplateName] = useState(
    initialProposal?.evaluationTemplateName || ""
  );
  const [enrolledCandidates, setEnrolledCandidates] = useState<CandidateLookupDto[]>(() =>
    (initialProposal?.candidates ?? []).map((c) => ({
      userId: c.userId,
      fullName: c.candidateName,
      email: c.candidateEmail,
    }))
  );
  const [selectedSkills, setSelectedSkills] = useState<SelectedSkillItem[]>(() =>
    (initialDraft?.skills ?? []).map((s) => ({
      skillId: s.skillId,
      skillCode: s.skillCode ?? s.skillId,
      skillName: s.skillName ?? s.skillCode ?? s.skillId,
      required: s.required,
      minScore: s.minScore,
    }))
  );
  const [customErrors, setCustomErrors] = useState<CustomFieldErrors>({});
  const [includeJdDraft, setIncludeJdDraft] = useState(Boolean(initialDraft));

  const [activeStep, setActiveStep] = useState<1 | 2>(1);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const {
    register,
    control,
    getValues,
    setValue,
    trigger,
    formState: { errors },
  } = useForm<StaffProposalFormValues>({
    resolver: zodResolver(staffProposalSchema),
    defaultValues: {
      title: initialDraft?.title || "",
      position: initialDraft?.position || "",
      level: initialDraft?.level || "INTERN",
      quantity:
        initialDraft?.quantity ?? Math.max(1, initialProposal?.candidates?.length || 1),
      city: initialDraft?.city ?? "Hà Nội",
      address: initialDraft?.address ?? "",
      workMode: initialDraft?.workMode || "ONSITE",
      salaryMin:
        initialDraft?.salaryMin != null ? Number(initialDraft.salaryMin) : undefined,
      salaryMax:
        initialDraft?.salaryMax != null ? Number(initialDraft.salaryMax) : undefined,
      deadline: initialDraft?.deadline || getDefaultDeadline(),
      description: initialDraft?.description ?? "",
      requirements: initialDraft?.requirements ?? "",
      benefits: initialDraft?.benefits ?? "",
      message: "",
    },
  });

  const watchedValues = useWatch({ control });

  const hasProposalChanges = useMemo(() => {
    if (!isEditing || !initialProposal) return true;
    const norm = (v?: string | null) => (v ?? "").trim();
    const normNum = (v?: number | string | null) => {
      if (v === "" || v == null) return null;
      const n = Number(v);
      return Number.isNaN(n) ? null : n;
    };

    if (norm(selectedBatchId) !== norm(initialProposal.iocBatchId)) return true;
    if (norm(assignedMentorId) !== norm(initialProposal.mentorId)) return true;
    if (norm(selectedTemplateId) !== norm(initialProposal.evaluationTemplateId)) return true;

    const initialCandidateIds = (initialProposal.candidates ?? []).map((c) => c.userId).sort();
    const currentCandidateIds = enrolledCandidates.map((c) => c.userId).sort();
    if (
      initialCandidateIds.length !== currentCandidateIds.length ||
      initialCandidateIds.some((id, idx) => id !== currentCandidateIds[idx])
    ) {
      return true;
    }

    if (includeJdDraft !== Boolean(initialDraft)) return true;
    if (norm(watchedValues.message).length > 0) return true;

    if (includeJdDraft && initialDraft) {
      if (norm(watchedValues.title) !== norm(initialDraft.title)) return true;
      if (norm(watchedValues.position) !== norm(initialDraft.position)) return true;
      if ((watchedValues.level ?? initialDraft.level ?? "INTERN") !== (initialDraft.level ?? "INTERN")) return true;
      const initialQty = initialDraft.quantity ?? Math.max(1, initialProposal.candidates?.length || 1);
      if (Number(watchedValues.quantity ?? initialQty) !== Number(initialQty)) return true;
      if (norm(watchedValues.city) !== norm(initialDraft.city ?? "Hà Nội")) return true;
      if (norm(watchedValues.address) !== norm(initialDraft.address ?? "")) return true;
      if ((watchedValues.workMode ?? initialDraft.workMode ?? "ONSITE") !== (initialDraft.workMode ?? "ONSITE")) return true;
      if (normNum(watchedValues.salaryMin) !== normNum(initialDraft.salaryMin)) return true;
      if (normNum(watchedValues.salaryMax) !== normNum(initialDraft.salaryMax)) return true;
      if (norm(watchedValues.deadline) !== norm(initialDraft.deadline || getDefaultDeadline())) return true;
      if (norm(watchedValues.description) !== norm(initialDraft.description ?? "")) return true;
      if (norm(watchedValues.requirements) !== norm(initialDraft.requirements ?? "")) return true;
      if (norm(watchedValues.benefits) !== norm(initialDraft.benefits ?? "")) return true;

      const normalizeSkill = (codeOrId: string, name: string, req: boolean, minScore: number) =>
        `${toCanonicalSkillCode(name, codeOrId).toUpperCase()}:${req ? 1 : 0}:${Number(minScore)}`;
      const initialSkillSet = (initialDraft.skills ?? [])
        .map((s) => normalizeSkill(s.skillCode ?? s.skillId, s.skillName ?? s.skillCode ?? s.skillId, s.required, s.minScore))
        .sort();
      const currentSkillSet = selectedSkills
        .map((s) => normalizeSkill(s.skillCode || s.skillId, s.skillName, s.required, s.minScore))
        .sort();
      if (
        initialSkillSet.length !== currentSkillSet.length ||
        initialSkillSet.some((item, idx) => item !== currentSkillSet[idx])
      ) {
        return true;
      }
    }
    return false;
  }, [
    isEditing,
    initialProposal,
    initialDraft,
    selectedBatchId,
    assignedMentorId,
    selectedTemplateId,
    enrolledCandidates,
    includeJdDraft,
    watchedValues,
    selectedSkills,
  ]);

  const canConfirmDirectly = Boolean(
    isEditing &&
      initialProposal &&
      isEditableTurn &&
      !hasProposalChanges &&
      initialProposal.iocBatchId?.trim() &&
      initialProposal.mentorId &&
      (initialProposal.candidates?.length ?? 0) > 0 &&
      initialDraft?.title?.trim() &&
      initialDraft?.position?.trim() &&
      initialDraft?.deadline &&
      initialDraft?.skills?.some((s) => s.required)
  );

  // 1. Danh sách doanh nghiệp đang hoạt động
  const { data: companies = [], isLoading: loadingCompanies } = useQuery({
    queryKey: ["staff-propose-companies"],
    queryFn: async () => (await internalProposalsApi.listActiveCompanies()).data ?? [],
    enabled: !isEditing,
  });

  // 2. Danh sách tài khoản HR thuộc công ty đã chọn
  const { data: companyHrs = [], isFetching: loadingCompanyHrs } = useQuery({
    queryKey: ["staff-propose-company-hrs", companyId],
    queryFn: async () => (await internalProposalsApi.listCompanyHrAccounts(companyId)).data ?? [],
    enabled: !isEditing && Boolean(companyId),
  });

  const activeCompanyHrs = useMemo(
    () => companyHrs.filter((hr) => !hr.locked),
    [companyHrs]
  );

  const updateEnrolledCandidates = useCallback(
    (updater: (prev: CandidateLookupDto[]) => CandidateLookupDto[]) => {
      setEnrolledCandidates((prev) => {
        const next = updater(prev);
        if (!isEditing && !includeJdDraft) {
          setValue("quantity", Math.max(1, next.length), { shouldDirty: true, shouldValidate: true });
        }
        if (next.length > 0) {
          setCustomErrors((curr) => (curr.candidates ? { ...curr, candidates: undefined } : curr));
        }
        return next;
      });
    },
    [setValue, isEditing, includeJdDraft]
  );

  const updateSkills = useCallback((next: SetStateAction<SelectedSkillItem[]>) => {
    setSelectedSkills(next);
  }, []);

  const applyEvaluationTemplate = useCallback(
    (tpl: EvaluationTemplateResponse, mode: "replace" | "merge") => {
      const mapped: SelectedSkillItem[] = (tpl.criteria ?? []).map((c) => ({
        skillId: String(c.skillId),
        skillCode: toCanonicalSkillCode(c.skillName || "", c.skillCode || String(c.skillId)),
        skillName: c.skillName || c.skillCode || "Kỹ năng",
        required: c.required !== false,
        minScore: typeof c.minScore === "number" && c.minScore >= 0 ? c.minScore : 60,
      }));
      setSelectedTemplateId(tpl.id);
      setSelectedTemplateName(tpl.name);
      if (mode === "replace") {
        updateSkills(mapped);
        toast.success(`Đã nạp ${mapped.length} tiêu chí từ mẫu "${tpl.name}".`);
      } else {
        updateSkills((prev) => {
          const existingIds = new Set(prev.map((s) => String(s.skillId).toLowerCase()));
          const existingCodes = new Set(
            prev.map((s) => toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId).toUpperCase())
          );
          const toAdd = mapped.filter(
            (m) =>
              !existingIds.has(String(m.skillId).toLowerCase()) &&
              !existingCodes.has((m.skillCode || "").toUpperCase())
          );
          toast.success(
            toAdd.length > 0
              ? `Đã gộp thêm ${toAdd.length} tiêu chí mới từ mẫu "${tpl.name}".`
              : `Tất cả tiêu chí của mẫu "${tpl.name}" đã có sẵn trong JD.`
          );
          return [...prev, ...toAdd];
        });
      }
    },
    [updateSkills]
  );

  const scrollToAndFocusField = useCallback((elementId: string, focusId?: string, delayMs = 0) => {
    const run = () => {
      window.requestAnimationFrame(() => {
        const container = document.getElementById(elementId);
        if (container && typeof container.scrollIntoView === "function") {
          container.scrollIntoView({ behavior: "smooth", block: "center" });
        }
        const target = (focusId ? document.getElementById(focusId) : container) as HTMLElement | null;
        if (target && typeof target.focus === "function") {
          window.setTimeout(() => {
            target.focus({ preventScroll: true });
          }, 220);
        }
      });
    };
    if (delayMs > 0) {
      window.setTimeout(run, delayMs);
    } else {
      run();
    }
  }, []);

  const validateStep1AndFocusFirstError = useCallback(async (): Promise<boolean> => {
    const nextCustom: CustomFieldErrors = {};
    const orderedErrors: Array<{ elementId: string; focusId?: string; message: string }> = [];

    if (!isEditing && !companyId) {
      const msg = "Vui lòng chọn Công ty tiếp nhận trước";
      nextCustom.company = msg;
      orderedErrors.push({ elementId: "staff-jd-company", message: msg });
    }
    if (!isEditing && !targetHrId) {
      const msg = "Vui lòng chọn tài khoản HR của công ty để gửi đề xuất";
      nextCustom.targetHr = msg;
      orderedErrors.push({ elementId: "staff-jd-hr", message: msg });
    }
    if (!selectedBatchId.trim()) {
      const msg = "Vui lòng chọn Đợt thực tập IOC";
      nextCustom.batch = msg;
      orderedErrors.push({ elementId: "staff-jd-batch", message: msg });
    }
    if (!assignedMentorId) {
      const msg = "Vui lòng chọn Mentor phụ trách";
      nextCustom.mentor = msg;
      orderedErrors.push({ elementId: "staff-jd-mentor", message: msg });
    }
    if (enrolledCandidates.length === 0) {
      const msg = "Vui lòng chọn ít nhất 1 ứng viên tham gia JD & đợt thực tập";
      nextCustom.candidates = msg;
      orderedErrors.push({
        elementId: "staff-jd-candidates",
        focusId: "staff-jd-candidates-search",
        message: msg,
      });
    }
    setCustomErrors(nextCustom);

    const vals = getValues();
    if (includeJdDraft) {
      if (!vals.title?.trim()) {
        orderedErrors.push({ elementId: "staff-jd-title", message: "Tiêu đề JD không được để trống" });
      }
      if (!vals.position?.trim()) {
        orderedErrors.push({ elementId: "staff-jd-position", message: "Vị trí tuyển dụng không được để trống" });
      }
      if (!vals.deadline?.trim() || vals.deadline < toLocalDateInput(new Date())) {
        orderedErrors.push({ elementId: "staff-jd-deadline", message: "Hạn nộp hồ sơ phải từ hôm nay trở đi" });
      }
    }

    const zodValid = await trigger();
    if (!zodValid) {
      const parsed = staffProposalSchema.safeParse(vals);
      if (!parsed.success) {
        const fieldOrder: Array<keyof StaffProposalFormValues> = [
          "title",
          "position",
          "level",
          "quantity",
          "workMode",
          "salaryMin",
          "salaryMax",
          "deadline",
        ];
        const issueByField = new Map<string, string>();
        for (const issue of parsed.error.issues) {
          const key = String(issue.path[0] ?? "");
          if (key && !issueByField.has(key)) {
            issueByField.set(key, issue.message);
          }
        }
        for (const field of fieldOrder) {
          const msg = issueByField.get(field);
          if (msg) {
            orderedErrors.push({ elementId: `staff-jd-${field}`, message: msg });
          }
        }
      }
    }

    if (orderedErrors.length > 0) {
      const first = orderedErrors[0];
      const switching = activeStep !== 1;
      if (switching) setActiveStep(1);
      scrollToAndFocusField(first.elementId, first.focusId, switching ? 80 : 0);
      toast.error(first.message);
      return false;
    }

    return true;
  }, [
    isEditing,
    companyId,
    targetHrId,
    selectedBatchId,
    assignedMentorId,
    enrolledCandidates.length,
    includeJdDraft,
    trigger,
    getValues,
    activeStep,
    scrollToAndFocusField,
  ]);

  const handleNextStep = async () => {
    const ok = await validateStep1AndFocusFirstError();
    if (ok) {
      setActiveStep(2);
      window.scrollTo({ top: 0, behavior: "smooth" });
    }
  };

  const handleSubmitProposal = async () => {
    if (isSubmitting || !isEditableTurn) return;
    const ok = await validateStep1AndFocusFirstError();
    if (!ok) return;

    if (includeJdDraft) {
      const hasRequiredSkill = selectedSkills.some((s) => s.required);
      if (!hasRequiredSkill) {
        setActiveStep(2);
        toast.error("Cần chọn ít nhất 1 kỹ năng bắt buộc ở Bước 2 để gửi kèm bản nháp JD hoàn chỉnh");
        return;
      }
    }

    const values = getValues();
    const resolvedDurationWeeks = iocBatchDurationWeeks ?? 12;
    const jdDraftPayload = includeJdDraft
      ? {
          title: values.title?.trim() || "",
          position: values.position?.trim() || "",
          level: values.level || ("INTERN" as const),
          quantity: isEditing
            ? Math.max(1, Number(values.quantity || 1))
            : Math.max(1, enrolledCandidates.length),
          city: values.city?.trim() || undefined,
          address: values.address?.trim() || undefined,
          workMode: values.workMode || ("ONSITE" as const),
          salaryMin:
            values.salaryMin != null && !Number.isNaN(values.salaryMin) && values.salaryMin >= 0
              ? values.salaryMin
              : undefined,
          salaryMax:
            values.salaryMax != null && !Number.isNaN(values.salaryMax) && values.salaryMax >= 0
              ? values.salaryMax
              : undefined,
          description: values.description?.trim() || undefined,
          requirements: values.requirements?.trim() || undefined,
          benefits: values.benefits?.trim() || undefined,
          deadline: values.deadline || getDefaultDeadline(),
          skills: selectedSkills.map((s) => ({
            skillId: toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId),
            required: s.required,
            minScore: s.minScore,
          })),
        }
      : undefined;

    try {
      setIsSubmitting(true);
      if (canConfirmDirectly && initialProposal) {
        const res = await internalProposalsApi.confirmProposal(initialProposal.id);
        toast.success("Đã xác nhận giữ nguyên thông tin và tạo JD Nội bộ mới thành công!");
        if (res.data) {
          queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
        }
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", initialProposal.id] });
        queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
        queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
        navigate("/staff/internal-proposals");
        return;
      }

      if (isEditing && initialProposal) {
        const res = await internalProposalsApi.reviewProposalByStaff(initialProposal.id, {
          iocBatchId: selectedBatchId.trim(),
          iocBatchName: iocBatchName.trim() || selectedBatchId.trim(),
          durationWeeks: resolvedDurationWeeks,
          assignedMentorId,
          evaluationTemplateId: selectedTemplateId || undefined,
          evaluationTemplateName: selectedTemplateId ? selectedTemplateName || undefined : undefined,
          enrolledCandidateIds: enrolledCandidates.map((c) => c.userId),
          ...(jdDraftPayload ? { jdDraft: jdDraftPayload } : {}),
          comment: values.message?.trim() || undefined,
        });
        toast.success(
          "Đã lưu chỉnh sửa đề xuất (khóa thực tập & nội dung JD) và gửi lại HR xác nhận!"
        );
        if (res.data) {
          queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
        }
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", initialProposal.id] });
        queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
        navigate("/staff/internal-proposals");
        return;
      }

      await internalProposalsApi.createStaffPrivateJdProposal({
        companyId,
        targetHrId,
        ...(jdDraftPayload ?? { quantity: Math.max(1, enrolledCandidates.length) }),
        iocBatchId: selectedBatchId.trim(),
        iocBatchName: iocBatchName.trim() || selectedBatchId.trim(),
        durationWeeks: resolvedDurationWeeks,
        assignedMentorId,
        evaluationTemplateId: selectedTemplateId || undefined,
        evaluationTemplateName: selectedTemplateId ? selectedTemplateName || undefined : undefined,
        enrolledCandidateIds: enrolledCandidates.map((c) => c.userId),
        message: values.message?.trim() || undefined,
      });

      const chosenHr = companyHrs.find((h) => h.id === targetHrId);
      toast.success(
        includeJdDraft
          ? `Đã gửi đề xuất kèm nội dung JD tới HR ${chosenHr?.fullName || chosenHr?.email || ""}! Khi HR đồng ý xác nhận (hoặc chỉnh sửa và 2 bên chốt), JD Nội bộ sẽ được kích hoạt.`
          : `Đã gửi Danh sách ứng viên, Mentor & Đợt IOC tới HR ${chosenHr?.fullName || chosenHr?.email || ""}! HR sẽ kiểm tra và soạn JD để gửi lại bạn xác nhận.`
      );
      queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
      navigate("/staff/internal-proposals");
    } catch (err: unknown) {
      if (shouldToastInCatch(err)) {
        toast.error(
          extractJobErrorMessage(
            err,
            "Không thể gửi đề xuất JD Nội bộ, vui lòng kiểm tra lại thông tin"
          )
        );
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="mx-auto max-w-5xl space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-border pb-4">
        <div className="flex items-center gap-3">
          <Button
            variant="ghost"
            size="sm"
            onClick={handleBack}
            leftIcon={<ArrowLeft className="h-4 w-4" />}
          >
            Quay lại
          </Button>
          <div>
            <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
              <ShieldCheck className="h-5 w-5 text-indigo-600" />
              {isEditing
                ? `Kiểm tra & Chỉnh sửa Đề xuất (${initialProposal?.jdDraft?.title || initialProposal?.title})`
                : "Đề xuất JD Nội bộ (Private IOC) gửi Doanh nghiệp"}
            </h1>
            <p className="text-xs text-muted mt-0.5">
              {isEditing
                ? "Staff có thể chỉnh sửa cả thông tin Khóa thực tập IOC (Đợt, Mentor, Mẫu, Ứng viên) lẫn nội dung JD & kỹ năng, sau đó gửi lại HR xác nhận."
                : "Chọn Công ty & tài khoản HR tiếp nhận, thiết lập đợt IOC, Mentor, ứng viên và kỹ năng — HR sẽ xem xét, trao đổi và xác nhận kích hoạt."}
            </p>
          </div>
        </div>
      </div>

      {isEditing && !isEditableTurn && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-3.5 text-xs text-amber-900 flex items-start gap-2.5">
          <Lock className="h-4 w-4 shrink-0 mt-0.5 text-amber-700" />
          <div>
            <p className="font-bold">Đề xuất hiện đang chờ phía HR hoặc đã hoàn tất</p>
            <p className="mt-0.5">
              Staff chỉ có thể chỉnh sửa và gửi thay đổi khi đề xuất đang ở lượt kiểm tra của Staff.
            </p>
          </div>
        </div>
      )}

      {/* Stepper 2 bước */}
      <div className="flex border-b border-border">
        <button
          type="button"
          onClick={() => setActiveStep(1)}
          className={cn(
            "flex items-center gap-2 px-6 py-3 border-b-2 font-semibold text-sm transition-all cursor-pointer",
            activeStep === 1
              ? "border-primary text-primary"
              : "border-transparent text-muted hover:text-foreground"
          )}
        >
          <FileText className="h-4 w-4" />
          <span>1. Công ty, HR &amp; Thiết lập Thực tập</span>
        </button>

        {includeJdDraft && (
          <button
            type="button"
            onClick={handleNextStep}
            className={cn(
              "flex items-center gap-2 px-6 py-3 border-b-2 font-semibold text-sm transition-all cursor-pointer",
              activeStep === 2
                ? "border-primary text-primary"
                : "border-transparent text-muted hover:text-foreground"
            )}
          >
            <Layers className="h-4 w-4" />
            <span>2. Kỹ năng yêu cầu</span>
            <span className="text-xs px-2 py-0.5 rounded-full bg-slate-100 text-slate-700 font-bold">
              {selectedSkills.length}
            </span>
          </button>
        )}
      </div>

      <form onSubmit={(e) => e.preventDefault()}>
        <div className={activeStep === 1 ? "block" : "hidden"}>
          <Card>
            <CardHeader>
              <CardTitle>Thông tin đề xuất JD Nội bộ gửi Doanh nghiệp</CardTitle>
            </CardHeader>

            <CardContent className="space-y-5">
              {/* KHỐI CÔNG TY & HR: CHỈ XEM KHI SỬA ĐỀ XUẤT, CHỌN MỚI KHI TẠO ĐỀ XUẤT */}
              {isEditing && initialProposal ? (
                <div className="rounded-xl border border-sky-200 bg-sky-50/50 p-4 grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
                  <div>
                    <span className="text-slate-500">Doanh nghiệp tiếp nhận:</span>
                    <p className="font-bold text-slate-900 mt-0.5">{initialProposal.companyName}</p>
                  </div>
                  <div>
                    <span className="text-slate-500">Tài khoản HR phụ trách:</span>
                    <p className="font-bold text-slate-900 mt-0.5">
                      {initialProposal.targetHrName || initialProposal.targetHrEmail || "HR doanh nghiệp"}
                      {initialProposal.targetHrName && initialProposal.targetHrEmail
                        ? ` (${initialProposal.targetHrEmail})`
                        : ""}
                    </p>
                  </div>
                </div>
              ) : (
                <div className="rounded-xl border border-sky-200 bg-sky-50/50 p-4 space-y-4">
                <div className="flex items-center gap-2 text-sky-950">
                  <Building2 className="h-4 w-4 text-sky-600" />
                  <h3 className="text-sm font-bold">
                    Nơi tiếp nhận đề xuất (Chọn Công ty trước để lọc tài khoản HR)
                  </h3>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label htmlFor="staff-jd-company" className="block text-sm font-medium text-foreground">
                      1. Chọn Công ty tiếp nhận <span className="text-danger">*</span>
                    </label>
                    <select
                      id="staff-jd-company"
                      value={companyId}
                      disabled={loadingCompanies}
                      onChange={(e) => {
                        const val = e.target.value;
                        setCompanyId(val);
                        setTargetHrId("");
                        if (val) {
                          setCustomErrors((curr) => ({ ...curr, company: undefined, targetHr: undefined }));
                        }
                        const found = companies.find((c) => c.id === val);
                        if (found?.city) {
                          setValue("city", found.city, { shouldDirty: true });
                        }
                      }}
                      className={cn(
                        "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none",
                        customErrors.company
                          ? "border-danger ring-2 ring-danger/20"
                          : "border-border focus:border-primary"
                      )}
                    >
                      <option value="">
                        {loadingCompanies ? "Đang tải danh sách công ty..." : "-- Chọn Công ty muốn gửi đề xuất --"}
                      </option>
                      {companies.map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.name}
                          {c.city ? ` (${c.city})` : ""}
                        </option>
                      ))}
                    </select>
                    {customErrors.company && (
                      <p className="text-xs text-danger font-medium">{customErrors.company}</p>
                    )}
                  </div>

                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <label htmlFor="staff-jd-hr" className="block text-sm font-medium text-foreground">
                        2. Chọn HR của công ty nhận đề xuất <span className="text-danger">*</span>
                      </label>
                      {loadingCompanyHrs && (
                        <span className="inline-flex items-center gap-1 text-[11px] text-sky-700">
                          <Loader2 className="h-3 w-3 animate-spin" /> Đang lọc HR...
                        </span>
                      )}
                    </div>
                    <select
                      id="staff-jd-hr"
                      value={targetHrId}
                      disabled={!companyId || loadingCompanyHrs}
                      onChange={(e) => {
                        const val = e.target.value;
                        setTargetHrId(val);
                        if (val) {
                          setCustomErrors((curr) => ({ ...curr, targetHr: undefined }));
                        }
                      }}
                      className={cn(
                        "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none disabled:bg-slate-100 disabled:text-slate-500",
                        customErrors.targetHr
                          ? "border-danger ring-2 ring-danger/20"
                          : "border-border focus:border-primary"
                      )}
                    >
                      <option value="">
                        {!companyId
                          ? "-- Vui lòng chọn Công ty trước --"
                          : loadingCompanyHrs
                            ? "Đang tải danh sách HR của công ty..."
                            : activeCompanyHrs.length === 0
                              ? "-- Công ty này chưa có tài khoản HR hoạt động --"
                              : `-- Chọn HR nhận đề xuất (${activeCompanyHrs.length} HR) --`}
                      </option>
                      {companyHrs.map((hr) => (
                        <option key={hr.id} value={hr.id} disabled={hr.locked}>
                          {hr.fullName} ({hr.email}){hr.locked ? " [Đã khóa]" : ""}
                        </option>
                      ))}
                    </select>
                    {customErrors.targetHr && (
                      <p className="text-xs text-danger font-medium">{customErrors.targetHr}</p>
                    )}
                    {companyId && !loadingCompanyHrs && activeCompanyHrs.length === 0 && (
                      <p className="text-xs text-amber-700 font-medium">
                        Công ty này hiện chưa có tài khoản HR nào đang hoạt động. Bạn có thể cấp tài khoản HR tại mục Doanh nghiệp &amp; HR.
                      </p>
                    )}
                  </div>
                </div>
              </div>
              )}

              <InternalInternshipSetupCard
                queryPrefix="staff-propose"
                idPrefix="staff-jd"
                selectedBatchId={selectedBatchId}
                onBatchChange={({ id: bId, name: bName, durationWeeks: wks, endDate }) => {
                  setSelectedBatchId(bId);
                  setIocBatchName(bName);
                  setIocBatchDurationWeeks(wks);
                  if (bId.trim()) {
                    setCustomErrors((curr) => ({ ...curr, batch: undefined }));
                  }
                  setSelectedTemplateId("");
                  setSelectedTemplateName("");
                  if (endDate) {
                    setValue("deadline", endDate.slice(0, 10), { shouldDirty: true });
                  }
                }}
                assignedMentorId={assignedMentorId}
                onMentorChange={(val) => {
                  setAssignedMentorId(val);
                  if (val) {
                    setCustomErrors((curr) => ({ ...curr, mentor: undefined }));
                  }
                }}
                selectedTemplateId={selectedTemplateId}
                onTemplateSelect={(tpl) => {
                  if (!tpl) {
                    setSelectedTemplateId("");
                    setSelectedTemplateName("");
                    return;
                  }
                  setSelectedTemplateId(tpl.id);
                  setSelectedTemplateName(tpl.name);
                  if (selectedSkills.length === 0) {
                    applyEvaluationTemplate(tpl, "replace");
                  }
                }}
                onApplyTemplate={applyEvaluationTemplate}
                hasExistingSkills={selectedSkills.length > 0}
                skillCount={selectedSkills.length}
                onGoToSkillsStep={() => setActiveStep(2)}
                enrolledCandidates={enrolledCandidates}
                onEnrolledCandidatesChange={updateEnrolledCandidates}
                errors={customErrors}
              />

              {/* Lời nhắn gửi HR luôn hiển thị */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Lời nhắn trao đổi gửi tới HR (hiển thị ngay trong khung chat Zalo)
                </label>
                <textarea
                  rows={2}
                  placeholder="VD: Gửi chị HR xem giúp danh sách thực tập sinh & đợt IOC này, chị bổ sung thông tin JD và gửi lại bên em xác nhận nhé..."
                  className="w-full rounded-lg border border-sky-200 bg-sky-50/40 p-3 text-sm text-foreground outline-none focus:border-sky-500"
                  {...register("message")}
                />
              </div>

              {/* Tùy chọn mở rộng: Điền sẵn thông tin JD & Kỹ năng */}
              <label className="flex items-start gap-3 rounded-xl border border-indigo-200 bg-indigo-50/50 p-3.5 cursor-pointer">
                <input
                  type="checkbox"
                  checked={includeJdDraft}
                  onChange={(e) => {
                    const checked = e.target.checked;
                    setIncludeJdDraft(checked);
                    if (!checked) setActiveStep(1);
                  }}
                  className="mt-0.5 h-4 w-4 rounded border-indigo-300 text-indigo-600 focus:ring-indigo-500"
                />
                <div className="text-xs">
                  <span className="font-bold text-indigo-950">
                    Điền sẵn nội dung JD &amp; kỹ năng yêu cầu (Tùy chọn mở rộng)
                  </span>
                  <p className="text-indigo-800/90 mt-0.5">
                    Mặc định Staff chỉ cần gửi Đợt IOC, Giảng viên &amp; Danh sách ứng viên để HR kiểm tra và tự tạo JD. Bật tùy chọn này nếu bạn muốn điền sẵn cả JD &amp; kỹ năng (HR đồng ý không sửa gì có thể chốt kích hoạt ngay ở lượt 1).
                  </p>
                </div>
              </label>

              {includeJdDraft && (
                <>
                  {/* Tiêu đề & Vị trí */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <Input
                  id="staff-jd-title"
                  label="Tiêu đề tin tuyển dụng"
                  required
                  placeholder="Ví dụ: Thực tập sinh Java Backend — Đợt IOC Mùa Đông"
                  error={errors.title?.message}
                  {...register("title")}
                />
                <Input
                  id="staff-jd-position"
                  label="Vị trí tuyển dụng"
                  required
                  placeholder="Ví dụ: Java Backend Intern, Frontend Engineer..."
                  error={errors.position?.message}
                  {...register("position")}
                />
              </div>

              {/* Cấp bậc, Hình thức cố định, Số lượng tự đồng bộ */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <div className="space-y-1.5">
                  <label htmlFor="staff-jd-level" className="block text-sm font-medium text-foreground">
                    Cấp bậc <span className="text-danger">*</span>
                  </label>
                  <select
                    id="staff-jd-level"
                    className="w-full h-10 px-3 py-2 text-sm rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
                    {...register("level")}
                  >
                    <option value="INTERN">Thực tập (Intern)</option>
                    <option value="FRESHER">Fresher</option>
                    <option value="JUNIOR">Junior</option>
                    <option value="MIDDLE">Middle</option>
                    <option value="SENIOR">Senior</option>
                  </select>
                </div>

                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">
                    Hình thức làm việc <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    readOnly
                    value="Thực tập (Internship)"
                    className="w-full h-10 px-3 py-2 text-sm rounded-lg border border-border bg-slate-50 text-slate-600 cursor-not-allowed"
                  />
                  <p className="text-[11px] text-indigo-700">Cố định Thực tập (Internship) cho JD Nội bộ IOC</p>
                </div>

                <div className="space-y-1">
                  <Input
                    id="staff-jd-quantity"
                    label="Số lượng tuyển"
                    type="number"
                    required
                    readOnly={!isEditing}
                    min={1}
                    className={cn(!isEditing && "bg-indigo-50/60 font-semibold text-indigo-900")}
                    error={errors.quantity?.message}
                    {...register("quantity", { valueAsNumber: true })}
                  />
                  {!isEditing && (
                    <p className="text-[11px] text-indigo-700">
                      Tự động đồng bộ theo số ứng viên đã tích ({enrolledCandidates.length} người)
                    </p>
                  )}
                </div>
              </div>

              {/* Địa điểm & Chế độ */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <Input
                  label="Tỉnh / Thành phố"
                  placeholder="Hà Nội, Đà Nẵng, TP. HCM..."
                  {...register("city")}
                />
                <Input
                  label="Địa chỉ làm việc"
                  placeholder="Tòa nhà, số nhà, tên đường..."
                  {...register("address")}
                />
                <div className="space-y-1.5">
                  <label htmlFor="staff-jd-workMode" className="block text-sm font-medium text-foreground">
                    Chế độ làm việc <span className="text-danger">*</span>
                  </label>
                  <select
                    id="staff-jd-workMode"
                    className="w-full h-10 px-3 py-2 text-sm rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
                    {...register("workMode")}
                  >
                    <option value="ONSITE">Làm việc tại văn phòng (On-site)</option>
                    <option value="HYBRID">Linh hoạt (Hybrid)</option>
                    <option value="REMOTE">Làm từ xa (Remote)</option>
                  </select>
                </div>
              </div>

              {/* Lương & Hạn nộp */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <Input
                  id="staff-jd-salaryMin"
                  label="Lương / Trợ cấp tối thiểu (VNĐ)"
                  type="number"
                  min={0}
                  step={100000}
                  placeholder="Ví dụ: 3000000 (để trống nếu thỏa thuận)"
                  hint="Giữ nguyên khi gửi sang HR; HR chỉ sửa nếu cần điều chỉnh."
                  error={errors.salaryMin?.message}
                  {...register("salaryMin", { setValueAs: parseOptionalNumber })}
                />
                <Input
                  id="staff-jd-salaryMax"
                  label="Lương / Trợ cấp tối đa (VNĐ)"
                  type="number"
                  min={0}
                  step={100000}
                  placeholder="Ví dụ: 6000000 (để trống nếu thỏa thuận)"
                  error={errors.salaryMax?.message}
                  {...register("salaryMax", { setValueAs: parseOptionalNumber })}
                />
                <Input
                  id="staff-jd-deadline"
                  label="Hạn nộp hồ sơ"
                  type="date"
                  required
                  error={errors.deadline?.message}
                  {...register("deadline")}
                />
              </div>

              {/* Mô tả, Yêu cầu, Phúc lợi, Lời nhắn gửi HR */}
              <div className="space-y-4 pt-2 border-t border-border-subtle">
                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">Mô tả công việc</label>
                  <textarea
                    rows={3}
                    placeholder="Chi tiết công việc, đề tài dự án IOC dự kiến..."
                    className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground outline-none focus:border-primary"
                    {...register("description")}
                  />
                </div>

                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">Yêu cầu ứng viên</label>
                  <textarea
                    rows={3}
                    placeholder="Kiến thức chuyên môn, kỷ luật thực tập..."
                    className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground outline-none focus:border-primary"
                    {...register("requirements")}
                  />
                </div>

                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">Phúc lợi &amp; Quyền lợi</label>
                  <textarea
                    rows={3}
                    placeholder="Trợ cấp, hỗ trợ thiết bị, đào tạo, cơ hội lên chính thức..."
                    className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground outline-none focus:border-primary"
                    {...register("benefits")}
                  />
                </div>
              </div>
                </>
              )}

              <div className="flex justify-end pt-4">
                {includeJdDraft ? (
                  <Button variant="primary" onClick={handleNextStep}>
                    Tiếp tục: Kỹ năng yêu cầu
                  </Button>
                ) : (
                  <Button
                    variant="primary"
                    disabled={!isEditableTurn}
                    onClick={handleSubmitProposal}
                    isLoading={isSubmitting}
                    leftIcon={<Send className="h-4 w-4" />}
                  >
                    {isEditing
                      ? "Lưu thiết lập & Gửi lại HR xác nhận"
                      : "Gửi cho HR kiểm tra & tạo JD"}
                  </Button>
                )}
              </div>
            </CardContent>
          </Card>
        </div>

        {includeJdDraft && activeStep === 2 && (
          <div className="space-y-6">
            <div className="rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-3 text-xs text-indigo-900 space-y-1">
              <p>
                <strong>Bước cuối — Chọn kỹ năng yêu cầu:</strong> Chọn ít nhất 1 kỹ năng bắt buộc cho JD Nội bộ.
                Khi hai bên xác nhận hoàn tất, hệ thống sẽ tự động kích hoạt JD và ghi danh toàn bộ ứng viên vào đợt IOC.
              </p>
              {selectedTemplateName && (
                <p className="text-indigo-700">
                  Đang dùng khung tiêu chí từ mẫu: <strong>{selectedTemplateName}</strong> (bạn có thể thêm/sửa tự do bên dưới).
                </p>
              )}
            </div>

            <JobSkillPicker selectedSkills={selectedSkills} onChange={updateSkills} />

            <div className="flex items-center justify-between pt-4 border-t border-border">
              <Button
                variant="outline"
                onClick={() => setActiveStep(1)}
                leftIcon={<ArrowLeft className="h-4 w-4" />}
              >
                Quay lại: Công ty, HR &amp; Thông tin JD
              </Button>

              <Button
                variant={canConfirmDirectly ? "secondary" : "primary"}
                disabled={!isEditableTurn}
                onClick={handleSubmitProposal}
                isLoading={isSubmitting}
                leftIcon={canConfirmDirectly ? <ShieldCheck className="h-4 w-4" /> : <Send className="h-4 w-4" />}
              >
                {canConfirmDirectly
                  ? "Không đổi • Xác nhận tạo JD"
                  : isEditing
                    ? "Lưu thay đổi (JD & Thực tập) • Gửi lại HR"
                    : "Gửi đề xuất JD Nội bộ tới HR"}
              </Button>
            </div>
          </div>
        )}
      </form>
    </div>
  );
}

export default StaffProposePrivateJdPage;
