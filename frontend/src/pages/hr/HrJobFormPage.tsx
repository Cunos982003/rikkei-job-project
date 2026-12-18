import { useState, useEffect, useMemo, useCallback, useRef, type SetStateAction } from "react";
import { useParams, useNavigate, useSearchParams } from "react-router-dom";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  Save,
  Send,
  AlertTriangle,
  AlertCircle,
  CheckCircle2,
  Lock,
  Layers,
  FileText,
  Globe,
  ShieldCheck,
  Users,
  Search,
  X,
  UserCheck,
  ClipboardCheck,
  Sparkles,
} from "lucide-react";
import { toast } from "sonner";
import {
  hrJobsApi,
  type JobResponse,
  type CreateJobDto,
  type JobVisibility,
} from "../../api/endpoints/hrJobs.api";
import {
  internalProposalsApi,
  type CandidateEligibilityDto,
  type CandidateLookupDto,
} from "../../api/endpoints/internalProposals.api";
import { calcInclusiveWeeks } from "../../api/endpoints/internComplaints.api";
import { evaluationApi, type EvaluationTemplateResponse } from "../../api/endpoints/evaluation.api";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Card, CardHeader, CardTitle, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { JobSkillPicker, type SelectedSkillItem } from "../../components/hr/JobSkillPicker";
import { toCanonicalSkillCode } from "../../utils/skillUtils";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { JobStatusBadge } from "../../components/hr/JobStatusBadge";
import { cn } from "../../utils/cn";

function parseOptionalNumber(value: unknown): number | undefined {
  if (value === "" || value === null || value === undefined) return undefined;
  const num = typeof value === "number" ? value : Number(String(value).trim());
  return Number.isNaN(num) ? undefined : num;
}

// Schema xác thực Zod cho Bước 1
const jobFormSchema = z
  .object({
    title: z
      .string()
      .trim()
      .min(1, "Tiêu đề không được để trống")
      .max(255, "Tiêu đề không được vượt quá 255 ký tự"),
    position: z
      .string()
      .trim()
      .min(1, "Vị trí không được để trống")
      .max(255, "Vị trí không được vượt quá 255 ký tự"),
    level: z.enum(["INTERN", "FRESHER", "JUNIOR", "MIDDLE", "SENIOR"] as const, {
      message: "Vui lòng chọn cấp bậc",
    }),
    type: z.enum(["FULLTIME", "PARTTIME", "INTERNSHIP"] as const, {
      message: "Vui lòng chọn hình thức làm việc",
    }),
    quantity: z
      .number({ message: "Số lượng tuyển phải là số" })
      .int("Số lượng phải là số nguyên")
      .min(1, "Số lượng tuyển phải lớn hơn hoặc bằng 1"),
    city: z.string().optional(),
    address: z.string().optional(),
    workMode: z.enum(["ONSITE", "REMOTE", "HYBRID"] as const, {
      message: "Vui lòng chọn chế độ làm việc",
    }),
    salaryMin: z.number({ message: "Lương tối thiểu phải là số" }).min(0, "Lương tối thiểu không được âm").optional().nullable(),
    salaryMax: z.number({ message: "Lương tối đa phải là số" }).min(0, "Lương tối đa không được âm").optional().nullable(),
    deadline: z
      .string()
      .min(1, "Hạn nộp hồ sơ không được để trống")
      .refine((val) => {
        if (!val) return false;
        const today = toLocalDateInput(new Date());
        return val >= today;
      }, "Hạn nộp hồ sơ phải từ hôm nay trở đi"),
    description: z.string().optional(),
    requirements: z.string().optional(),
    benefits: z.string().optional(),
    preferredBatch: z.string().max(100, "Đợt thực tập tối đa 100 ký tự").optional(),
    durationWeeks: z.number().int("Thời lượng phải là số nguyên").min(1, "Thời lượng tối thiểu 1 tuần").optional().nullable(),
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

type JobFormValues = z.infer<typeof jobFormSchema>;

function toLocalDateInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function getDefaultDeadline(): string {
  const d = new Date();
  d.setDate(d.getDate() + 30);
  return toLocalDateInput(d);
}

export function HrJobFormPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams] = useSearchParams();
  const isEditing = Boolean(id);
  const proposalIdParam = !isEditing ? searchParams.get("proposalId") || "" : "";
  const initialVisibilityParam = !isEditing
    ? (searchParams.get("visibility")?.toUpperCase() === "PRIVATE" || Boolean(proposalIdParam)
        ? "PRIVATE"
        : "PUBLIC")
    : "PUBLIC";
  const initialTypeParam = searchParams.get("type");
  const initialJobType: "FULLTIME" | "PARTTIME" | "INTERNSHIP" =
    !isEditing &&
    (initialVisibilityParam === "PRIVATE" ||
      initialTypeParam === "INTERNSHIP" ||
      initialTypeParam === "PARTTIME")
      ? initialVisibilityParam === "PRIVATE"
        ? "INTERNSHIP"
        : (initialTypeParam as "INTERNSHIP" | "PARTTIME")
      : "FULLTIME";
  const initialBatchParam = !isEditing ? searchParams.get("preferredBatch") || "" : "";

  const [visibility, setVisibility] = useState<JobVisibility>(initialVisibilityParam);
  const [assignedMentorId, setAssignedMentorId] = useState<string>("");
  const [selectedBatchId, setSelectedBatchId] = useState<string>(initialBatchParam);
  const [iocBatchName, setIocBatchName] = useState<string>("");
  const [selectedTemplateId, setSelectedTemplateId] = useState<string>("");
  const [selectedTemplateName, setSelectedTemplateName] = useState<string>("");
  const [enrolledCandidates, setEnrolledCandidates] = useState<CandidateLookupDto[]>([]);
  const [candidateSearch, setCandidateSearch] = useState<string>("");
  const [proposalHydrated, setProposalHydrated] = useState(false);
  const [hydratedJobKey, setHydratedJobKey] = useState<string>("");
  const proposalResetRef = useRef<string | null>(null);
  const [privateFieldErrors, setPrivateFieldErrors] = useState<{
    batch?: string;
    mentor?: string;
    candidates?: string;
  }>({});

  const [activeStep, setActiveStep] = useState<1 | 2>(1);
  const [createdJobId, setCreatedJobId] = useState<string | null>(null);
  const [skillsOverride, setSkillsOverride] = useState<{
    version: number;
    items: SelectedSkillItem[];
  } | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [isApprovedConfirmOpen, setIsApprovedConfirmOpen] = useState(false);

  // Form setup
  const {
    register,
    reset,
    getValues,
    setValue,
    control,
    trigger,
    formState: { errors, isDirty },
  } = useForm<JobFormValues>({
    resolver: zodResolver(jobFormSchema),
    defaultValues: {
      title: "",
      position: "",
      level: initialJobType === "INTERNSHIP" ? "INTERN" : "JUNIOR",
      type: initialJobType,
      quantity: 1,
      city: "Hà Nội",
      address: "",
      workMode: "ONSITE",
      salaryMin: undefined,
      salaryMax: undefined,
      deadline: getDefaultDeadline(),
      description: "",
      requirements: "",
      benefits: "",
      preferredBatch: initialBatchParam,
      durationWeeks: undefined,
    },
  });
  const jobType = useWatch({ control, name: "type" });
  const watchedPreferredBatch = useWatch({ control, name: "preferredBatch" });
  const watchedAllFormValues = useWatch({ control });
  const activeBatchId = (visibility === "PRIVATE" ? selectedBatchId : watchedPreferredBatch || selectedBatchId || "").trim();

  // Helper đồng bộ danh sách ứng viên & tự động cập nhật Số lượng tuyển trên JD Nội bộ
  const updateEnrolledCandidates = useCallback(
    (updater: (prev: CandidateLookupDto[]) => CandidateLookupDto[]) => {
      setEnrolledCandidates((prev) => {
        const next = updater(prev);
        if (visibility === "PRIVATE") {
          setValue("quantity", Math.max(1, next.length), { shouldDirty: true, shouldValidate: true });
          if (next.length > 0) {
            setPrivateFieldErrors((curr) => (curr.candidates ? { ...curr, candidates: undefined } : curr));
          }
        }
        return next;
      });
    },
    [visibility, setValue]
  );

  // Tải danh sách Mentor, đợt IOC, và ứng viên khi chọn chế độ Private JD
  const { data: mentorOptions = [] } = useQuery({
    queryKey: ["hr-mentors-lookup"],
    queryFn: async () => (await internalProposalsApi.listMentors()).data ?? [],
    enabled: visibility === "PRIVATE",
  });

  const { data: iocBatchOptions = [] } = useQuery({
    queryKey: ["hr-ioc-batches-lookup"],
    queryFn: async () => (await internalProposalsApi.listIocBatches()).data ?? [],
    enabled: visibility === "PRIVATE" || jobType === "INTERNSHIP",
  });

  const selectedIocBatchObj = useMemo(
    () => iocBatchOptions.find((b) => b.id === activeBatchId) ?? null,
    [iocBatchOptions, activeBatchId]
  );

  // Tải danh sách Mẫu đánh giá năng lực theo Đợt thực tập IOC đã chọn
  const { data: batchEvaluationTemplates = [], isLoading: loadingBatchTemplates } = useQuery({
    queryKey: ["hr-batch-evaluation-templates", activeBatchId],
    queryFn: () => evaluationApi.getTemplates(undefined, "INTERNSHIP", activeBatchId || undefined, true),
    enabled: visibility === "PRIVATE" && Boolean(activeBatchId),
  });

  const { batchSpecificTemplates, globalFallbackTemplates } = useMemo(() => {
    const batchKey = activeBatchId.toLowerCase();
    const specific: EvaluationTemplateResponse[] = [];
    const fallback: EvaluationTemplateResponse[] = [];
    for (const tpl of batchEvaluationTemplates) {
      if (tpl.batchId && tpl.batchId.trim().toLowerCase() === batchKey) {
        specific.push(tpl);
      } else {
        fallback.push(tpl);
      }
    }
    return { batchSpecificTemplates: specific, globalFallbackTemplates: fallback };
  }, [batchEvaluationTemplates, activeBatchId]);

  const selectedTemplateObj = useMemo(
    () => batchEvaluationTemplates.find((t) => t.id === selectedTemplateId) ?? null,
    [batchEvaluationTemplates, selectedTemplateId]
  );

  const { data: rawCandidateEligibility = [] } = useQuery({
    queryKey: ["hr-candidate-eligibility", activeBatchId, id, candidateSearch],
    queryFn: async () =>
      (
        await internalProposalsApi.listCandidateEligibility({
          batchId: activeBatchId || undefined,
          jobId: id || undefined,
          keyword: candidateSearch,
        })
      ).data ?? [],
    enabled: visibility === "PRIVATE",
  });

  const candidateLookupList = useMemo<CandidateEligibilityDto[]>(() => {
    const deduped = new Map<string, CandidateEligibilityDto>();
    for (const c of rawCandidateEligibility) {
      const key = c.email?.trim().toLowerCase() || c.userId;
      if (!deduped.has(key)) {
        deduped.set(key, c);
      }
    }
    return Array.from(deduped.values());
  }, [rawCandidateEligibility]);

  // Tự động lọc bỏ ứng viên đã tham gia thực tập / không đủ điều kiện, chỉ giữ lại ứng viên khả dụng (và ứng viên đang được tích trong bản nháp)
  const { availableCandidateList, hiddenIneligibleCount } = useMemo(() => {
    const selectedIds = new Set(enrolledCandidates.map((x) => x.userId));
    const available: CandidateEligibilityDto[] = [];
    let hidden = 0;
    for (const cand of candidateLookupList) {
      const isAvailable = cand.eligible && !cand.hasActiveInternship;
      if (isAvailable || selectedIds.has(cand.userId)) {
        available.push(cand);
      } else {
        hidden += 1;
      }
    }
    return { availableCandidateList: available, hiddenIneligibleCount: hidden };
  }, [candidateLookupList, enrolledCandidates]);
  // Tải thông tin đề xuất thực tập nội bộ từ Mentor (nếu đi từ /hr/internal-proposals)
  const { data: proposalDetail } = useQuery({
    queryKey: ["hr-proposal-prefill", proposalIdParam],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(proposalIdParam)).data ?? null,
    enabled: Boolean(proposalIdParam) && !isEditing,
  });

  if (proposalDetail && !proposalHydrated && !isEditing) {
    setProposalHydrated(true);
    setVisibility("PRIVATE");
    setAssignedMentorId(proposalDetail.mentorId || "");
    setSelectedBatchId(proposalDetail.iocBatchId || "IOC-2026-B1");
    setIocBatchName(proposalDetail.iocBatchName || proposalDetail.iocBatchId || "");
    setEnrolledCandidates(
      (proposalDetail.candidates || []).map((c) => ({
        userId: c.userId,
        fullName: c.candidateName || c.candidateEmail || c.userId,
        email: c.candidateEmail || "",
        classCode: null,
      }))
    );
  }

  useEffect(() => {
    if (proposalDetail && !isEditing && proposalResetRef.current !== proposalDetail.id) {
      proposalResetRef.current = proposalDetail.id;
      reset({
        title: proposalDetail.title || "",
        position: proposalDetail.position || "",
        level: "INTERN",
        type: "INTERNSHIP",
        quantity: Math.max(1, proposalDetail.candidates?.length || 1),
        city: "Hà Nội",
        address: "",
        workMode: "HYBRID",
        salaryMin: undefined,
        salaryMax: undefined,
        deadline: getDefaultDeadline(),
        description: proposalDetail.topicName
          ? `Đề tài thực tập nội bộ IOC: ${proposalDetail.topicName}${proposalDetail.groupName ? ` (${proposalDetail.groupName})` : ""}.`
          : "",
        requirements: "• Thực hiện đầy đủ nhiệm vụ thực tập IOC theo phân công của Mentor phụ trách.",
        benefits: "• Được Mentor hướng dẫn 1-1 và ghi nhận điểm đánh giá kỹ năng trực tiếp lên hồ sơ năng lực.",
        preferredBatch: proposalDetail.iocBatchId || "IOC-2026-B1",
        durationWeeks: proposalDetail.durationWeeks || 12,
      });
    }
  }, [proposalDetail, isEditing, reset]);

  // Tải thông tin JD khi sửa
  const {
    data: jobData,
    dataUpdatedAt: jobDataUpdatedAt,
    isLoading: isJobLoading,
    refetch,
  } = useQuery({
    queryKey: ["hr", "job", id],
    queryFn: async () => {
      if (!id) return null;
      const res = await hrJobsApi.getJob(id);
      return res.data;
    },
    enabled: isEditing,
  });

  const job: JobResponse | null = jobData ?? null;

  const { data: editingProposalDetail } = useQuery({
    queryKey: ["internal-proposal-detail", job?.proposalId],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(job!.proposalId!)).data ?? null,
    enabled: Boolean(
      isEditing &&
        job?.visibility === "PRIVATE" &&
        (job?.status === "DRAFT" || job?.status === "REJECTED") &&
        job?.proposalId
    ),
  });

  const isStaffProposedEditable = Boolean(
    isEditing &&
      job?.visibility === "PRIVATE" &&
      (job?.status === "DRAFT" || job?.status === "REJECTED") &&
      editingProposalDetail?.createdByRole === "STAFF"
  );

  const defaultJobSkills = useMemo<SelectedSkillItem[]>(
    () =>
      job?.skills
        ? job.skills.map((s) => ({
            skillId: s.skillId,
            skillCode: s.skillCode,
            skillName: s.skillName,
            required: s.required,
            minScore: s.minScore,
          }))
        : [],
    [job]
  );

  const selectedSkills =
    skillsOverride && skillsOverride.version === jobDataUpdatedAt
      ? skillsOverride.items
      : defaultJobSkills;

  const setSelectedSkills = useCallback(
    (next: SetStateAction<SelectedSkillItem[]>) => {
      setSkillsOverride((prev) => {
        const current =
          prev && prev.version === jobDataUpdatedAt ? prev.items : defaultJobSkills;
        return {
          version: jobDataUpdatedAt,
          items: typeof next === "function" ? next(current) : next,
        };
      });
    },
    [jobDataUpdatedAt, defaultJobSkills]
  );

  // Phát hiện chính xác HR có chỉnh sửa bất kỳ nội dung nào so với bản đề xuất gốc từ Staff hay không
  const hasLocalChangesFromJob = useMemo(() => {
    if (!isStaffProposedEditable || !job) return false;
    const normStr = (v?: string | null) => (v ?? "").trim();
    const normNum = (v?: number | string | null) => {
      if (v == null || v === "") return null;
      const n = Number(v);
      return Number.isNaN(n) ? null : n;
    };

    const f = watchedAllFormValues;
    if (normStr(f.title) !== normStr(job.title)) return true;
    if (normStr(f.position) !== normStr(job.position)) return true;
    if ((f.level ?? job.level) !== job.level) return true;
    if ((f.type ?? job.type) !== job.type) return true;
    if (Number(f.quantity ?? job.quantity) !== Number(job.quantity)) return true;
    if (normStr(f.city) !== normStr(job.city)) return true;
    if (normStr(f.address) !== normStr(job.address)) return true;
    if ((f.workMode ?? job.workMode) !== job.workMode) return true;
    if (normNum(f.salaryMin) !== normNum(job.salaryMin)) return true;
    if (normNum(f.salaryMax) !== normNum(job.salaryMax)) return true;
    if (normStr(f.deadline) !== normStr(job.deadline)) return true;
    if (normStr(f.description) !== normStr(job.description)) return true;
    if (normStr(f.requirements) !== normStr(job.requirements)) return true;
    if (normStr(f.benefits) !== normStr(job.benefits)) return true;
    if (visibility !== (job.visibility === "PRIVATE" ? "PRIVATE" : "PUBLIC")) return true;
    if (normStr(assignedMentorId) !== normStr(job.assignedMentorId)) return true;
    if (normStr(selectedBatchId) !== normStr(job.iocBatchId || job.preferredBatch)) return true;
    if (normStr(selectedTemplateId) !== normStr(job.evaluationTemplateId)) return true;

    const origCandidates = [...(job.enrolledCandidates || []).map((c) => c.userId)].sort().join(",");
    const currCandidates = [...enrolledCandidates.map((c) => c.userId)].sort().join(",");
    if (origCandidates !== currCandidates) return true;

    const sig = (list: SelectedSkillItem[]) =>
      list
        .map((s) => `${String(s.skillId)}|${Boolean(s.required)}|${Number(s.minScore ?? 0)}`)
        .sort()
        .join(";");
    if (sig(selectedSkills) !== sig(defaultJobSkills)) return true;

    return false;
  }, [
    isStaffProposedEditable,
    job,
    watchedAllFormValues,
    visibility,
    assignedMentorId,
    selectedBatchId,
    selectedTemplateId,
    enrolledCandidates,
    selectedSkills,
    defaultJobSkills,
  ]);

  const requiresStaffReapproval = Boolean(
    isStaffProposedEditable &&
      (job?.status === "REJECTED" || editingProposalDetail?.hrModified || hasLocalChangesFromJob)
  );
  const canDirectActivateStaffDraft = Boolean(
    isStaffProposedEditable && job?.status === "DRAFT" && !requiresStaffReapproval
  );

  // Điền dữ liệu vào form khi đã tải xong (không ghi đè khi người dùng đang sửa)
  const nextJobHydrationKey = job ? `${job.id}|${job.updatedAt || ""}|${job.status || ""}` : "";
  if (job && !isDirty && nextJobHydrationKey && hydratedJobKey !== nextJobHydrationKey) {
    setHydratedJobKey(nextJobHydrationKey);
    setVisibility(job.visibility === "PRIVATE" ? "PRIVATE" : "PUBLIC");
    setAssignedMentorId(job.assignedMentorId || "");
    setSelectedBatchId(job.iocBatchId || job.preferredBatch || "");
    setIocBatchName(job.iocBatchName || job.iocBatchId || job.preferredBatch || "");
    setSelectedTemplateId(job.evaluationTemplateId || "");
    setSelectedTemplateName(job.evaluationTemplateName || "");
    setEnrolledCandidates(
      (job.enrolledCandidates || []).map((c) => ({
        userId: c.userId,
        fullName: c.candidateName || c.candidateEmail || c.userId,
        email: c.candidateEmail || "",
        classCode: null,
      }))
    );
  }

  useEffect(() => {
    if (job && !isDirty) {
      reset({
        title: job.title || "",
        position: job.position || "",
        level: job.level || "JUNIOR",
        type: job.type || "FULLTIME",
        quantity: job.quantity || 1,
        city: job.city || "",
        address: job.address || "",
        workMode: job.workMode || "ONSITE",
        salaryMin: job.salaryMin != null ? Number(job.salaryMin) : undefined,
        salaryMax: job.salaryMax != null ? Number(job.salaryMax) : undefined,
        deadline: job.deadline || "",
        description: job.description || "",
        requirements: job.requirements || "",
        benefits: job.benefits || "",
        preferredBatch: job.preferredBatch || "",
        durationWeeks: job.durationWeeks != null ? Number(job.durationWeeks) : undefined,
      });
    }
  }, [job, isDirty, reset]);

  // Kiểm tra trạng thái chỉ đọc (khóa sửa riêng đối với JD Nội bộ đã phê duyệt)
  const isLockedPrivateApproved = job?.visibility === "PRIVATE" && job?.status === "APPROVED";
  const isReadOnly = job?.status === "PENDING" || job?.status === "CLOSED" || isLockedPrivateApproved;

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
        setSelectedSkills(mapped);
        toast.success(
          `Đã nạp ${mapped.length} tiêu chí từ mẫu "${tpl.name}". Bạn có thể thêm hoặc chỉnh sửa tự do ở Bước 2.`
        );
      } else {
        setSelectedSkills((prev) => {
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
    [setSelectedSkills]
  );

  // Hàm lưu dữ liệu chung (tạo mới kèm skills/activateImmediately hoặc sửa kèm skills)
  const saveJobData = async (
    formValues: JobFormValues,
    options?: { activateImmediately?: boolean }
  ): Promise<{ id: string; status: JobResponse["status"] } | null> => {
    const selectedMentor = mentorOptions.find((m) => m.id === assignedMentorId);
    const effectiveType = visibility === "PRIVATE" ? "INTERNSHIP" : formValues.type;
    const resolvedBatchId =
      effectiveType === "INTERNSHIP"
        ? (selectedBatchId || formValues.preferredBatch || "").trim() || undefined
        : undefined;
    const resolvedQuantity =
      visibility === "PRIVATE"
        ? Math.max(1, enrolledCandidates.length)
        : formValues.quantity;
    const resolvedDurationWeeks =
      effectiveType === "INTERNSHIP"
        ? (selectedIocBatchObj?.durationWeeks ??
            calcInclusiveWeeks(selectedIocBatchObj?.startDate, selectedIocBatchObj?.endDate) ??
            (formValues.durationWeeks != null && !isNaN(formValues.durationWeeks) && formValues.durationWeeks >= 1
              ? formValues.durationWeeks
              : undefined))
        : undefined;
    const payload: CreateJobDto = {
      title: formValues.title.trim(),
      position: formValues.position.trim(),
      level: formValues.level,
      type: effectiveType,
      quantity: resolvedQuantity,
      city: formValues.city?.trim() || undefined,
      address: formValues.address?.trim() || undefined,
      workMode: formValues.workMode,
      salaryMin: formValues.salaryMin != null && !Number.isNaN(formValues.salaryMin) && formValues.salaryMin >= 0 ? formValues.salaryMin : undefined,
      salaryMax: formValues.salaryMax != null && !Number.isNaN(formValues.salaryMax) && formValues.salaryMax >= 0 ? formValues.salaryMax : undefined,
      deadline: formValues.deadline,
      description: formValues.description?.trim() || undefined,
      requirements: formValues.requirements?.trim() || undefined,
      benefits: formValues.benefits?.trim() || undefined,
      preferredBatch: resolvedBatchId,
      durationWeeks: resolvedDurationWeeks,
      visibility,
      assignedMentorId: visibility === "PRIVATE" && assignedMentorId ? assignedMentorId : undefined,
      assignedMentorEmail: visibility === "PRIVATE" ? selectedMentor?.email || job?.assignedMentorEmail || undefined : undefined,
      assignedMentorName: visibility === "PRIVATE" ? selectedMentor?.fullName || job?.assignedMentorName || undefined : undefined,
      iocBatchId: resolvedBatchId,
      iocBatchName: visibility === "PRIVATE" ? iocBatchName.trim() || selectedIocBatchObj?.name || resolvedBatchId : undefined,
      proposalId: !isEditing && proposalIdParam ? proposalIdParam : undefined,
      evaluationTemplateId: visibility === "PRIVATE" && selectedTemplateId ? selectedTemplateId : undefined,
      evaluationTemplateName: visibility === "PRIVATE" && selectedTemplateId ? selectedTemplateName || undefined : undefined,
      enrolledCandidateIds: visibility === "PRIVATE" ? enrolledCandidates.map((c) => c.userId) : undefined,
    };

    const skillItems = selectedSkills.map((s) => ({
      skillId: toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId),
      required: s.required,
      minScore: s.minScore,
    }));

    const effectiveJobId = id || createdJobId;

    if (!effectiveJobId) {
      // 1. Tạo mới JD kèm danh sách kỹ năng (và activateImmediately cho JD PRIVATE khi gửi duyệt ngay)
      const shouldActivateImmediately =
        visibility === "PRIVATE" && Boolean(options?.activateImmediately);
      const createRes = await hrJobsApi.createJob({
        ...payload,
        skills: skillItems,
        ...(shouldActivateImmediately ? { activateImmediately: true } : {}),
      });
      const created = createRes.data;
      if (!created?.id) {
        return null;
      }
      setCreatedJobId(created.id);
      return { id: created.id, status: created.status };
    }

    // 2. Cập nhật JD kèm kỹ năng trong cùng một request để không lỗi 409 khi APPROVED -> PENDING
    const updateRes = await hrJobsApi.updateJob(effectiveJobId, { ...payload, skills: skillItems });
    return {
      id: updateRes.data?.id || effectiveJobId,
      status: updateRes.data?.status ?? job?.status ?? "DRAFT",
    };
  };

  // Tự động cuộn mượt và focus vào trường bắt buộc đầu tiên còn thiếu/lỗi
  const scrollToAndFocusField = useCallback(
    (elementId: string, focusId?: string, delayMs = 0) => {
      const run = () => {
        window.requestAnimationFrame(() => {
          const container = document.getElementById(elementId);
          if (container) {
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
    },
    []
  );

  // Kiểm tra toàn bộ trường bắt buộc Bước 1 và nhảy tới trường thiếu đầu tiên
  const validateStep1AndFocusFirstError = useCallback(
    async (options?: { requireCandidates?: boolean }): Promise<boolean> => {
      const requireCandidates = options?.requireCandidates ?? true;
      const nextPrivateErrors: { batch?: string; mentor?: string; candidates?: string } = {};
      const orderedErrors: Array<{ elementId: string; focusId?: string; message: string }> = [];

      if (visibility === "PRIVATE") {
        const currentBatch = (selectedBatchId || getValues("preferredBatch") || "").trim();
        if (!currentBatch) {
          const msg = "JD nội bộ (Private) bắt buộc phải chọn Đợt thực tập IOC";
          nextPrivateErrors.batch = msg;
          orderedErrors.push({ elementId: "job-field-batch", message: msg });
        }
        if (!assignedMentorId) {
          const msg = "JD nội bộ (Private) bắt buộc phải chọn Mentor phụ trách";
          nextPrivateErrors.mentor = msg;
          orderedErrors.push({ elementId: "job-field-mentor", message: msg });
        }
        if (requireCandidates && enrolledCandidates.length === 0) {
          const msg = "JD nội bộ (Private) cần chọn ít nhất 1 ứng viên tham gia";
          nextPrivateErrors.candidates = msg;
          orderedErrors.push({
            elementId: "job-field-candidates",
            focusId: "job-field-candidates-search",
            message: msg,
          });
        }
      }
      setPrivateFieldErrors(nextPrivateErrors);

      // Kích hoạt thông báo lỗi UI của react-hook-form và đọc danh sách lỗi tức thời từ Zod
      const zodValid = await trigger();
      if (!zodValid) {
        const parsed = jobFormSchema.safeParse(getValues());
        if (!parsed.success) {
          const fieldOrder: Array<keyof JobFormValues> = [
            "title",
            "position",
            "level",
            "type",
            "quantity",
            "preferredBatch",
            "durationWeeks",
            "city",
            "address",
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
              orderedErrors.push({ elementId: `job-field-${field}`, message: msg });
            }
          }
        }
      }

      if (orderedErrors.length > 0) {
        const first = orderedErrors[0];
        const switchingStep = activeStep !== 1;
        if (switchingStep) {
          setActiveStep(1);
        }
        scrollToAndFocusField(first.elementId, first.focusId, switchingStep ? 80 : 0);
        toast.error(first.message);
        return false;
      }

      return true;
    },
    [
      visibility,
      selectedBatchId,
      assignedMentorId,
      enrolledCandidates.length,
      getValues,
      trigger,
      activeStep,
      scrollToAndFocusField,
    ]
  );

  // Nút "Lưu nháp"
  const handleSaveDraft = async () => {
    if (isSaving) return;
    const isValid = await validateStep1AndFocusFirstError({ requireCandidates: false });
    if (!isValid) {
      return;
    }

    // Nếu tin đang APPROVED, mở modal xác nhận trước khi lưu
    if (job?.status === "APPROVED") {
      setIsApprovedConfirmOpen(true);
      return;
    }

    executeSaveDraft();
  };

  const executeSaveDraft = async () => {
    if (isSaving) return;
    try {
      setIsSaving(true);
      const values = getValues();
      const saved = await saveJobData(values);
      if (!saved?.id) {
        toast.error("Không nhận được mã tin tuyển dụng sau khi lưu. Vui lòng thử lại.");
        return;
      }

      toast.success("Đã lưu nháp tin tuyển dụng thành công");

      if (!isEditing) {
        navigate(`/hr/jobs/${saved.id}/edit`);
      } else {
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", job?.proposalId] });
        queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
        refetch();
      }
    } catch (err: unknown) {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể lưu tin tuyển dụng. Vui lòng thử lại."));
      }
    } finally {
      setIsSaving(false);
      setIsApprovedConfirmOpen(false);
    }
  };

  // Nút "Gửi duyệt"
  const handleSubmitForReview = async () => {
    if (isSaving) return;
    const isValid = await validateStep1AndFocusFirstError({ requireCandidates: true });
    if (!isValid) {
      return;
    }

    // Chặn tại client nếu chưa có >= 1 kỹ năng bắt buộc
    const hasRequiredSkill = selectedSkills.some((s) => s.required);
    if (!hasRequiredSkill) {
      setActiveStep(2);
      toast.error("Cần ít nhất 1 kỹ năng bắt buộc để tiếp tục");
      return;
    }

    try {
      setIsSaving(true);
      if (canDirectActivateStaffDraft && job?.proposalId) {
        await internalProposalsApi.acceptStaffProposal(job.proposalId);
        queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
        queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", job.proposalId] });
        toast.success(
          "Đã chấp nhận & kích hoạt JD Nội bộ thành công! Hệ thống đã đồng bộ ghi danh học viên vào đợt IOC."
        );
        navigate("/hr/internal-proposals");
        return;
      }

      const values = getValues();
      const isNewPrivateSubmit = !id && !createdJobId && visibility === "PRIVATE";
      const saved = await saveJobData(values, { activateImmediately: isNewPrivateSubmit });
      if (!saved?.id) {
        toast.error("Không nhận được mã tin tuyển dụng sau khi lưu. Vui lòng thử lại.");
        return;
      }

      let finalStatus = saved.status;
      if (!isNewPrivateSubmit || finalStatus === "DRAFT") {
        const submitRes = await hrJobsApi.submitJob(saved.id);
        finalStatus = submitRes.data?.status ?? finalStatus;
      }

      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
      if (job?.proposalId) {
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", job.proposalId] });
      }

      toast.success(
        requiresStaffReapproval
          ? "Đã lưu chỉnh sửa và gửi lại JD Nội bộ tới Cán bộ vận hành (Staff) chờ phê duyệt!"
          : visibility === "PRIVATE" && finalStatus === "APPROVED"
            ? "Đã chấp nhận & kích hoạt JD Nội bộ thành công! Hệ thống đã đồng bộ ghi danh học viên vào đợt IOC."
            : visibility === "PRIVATE"
              ? "Đã gửi JD Nội bộ tới Cán bộ vận hành (Staff) chờ phê duyệt. Sau khi Staff duyệt, hệ thống sẽ tự động ghi danh ứng viên vào đợt IOC!"
              : "Đã gửi duyệt tin tuyển dụng thành công"
      );
      navigate(isStaffProposedEditable ? "/hr/internal-proposals" : "/hr/jobs");
    } catch (err: unknown) {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi duyệt tin tuyển dụng. Vui lòng thử lại."));
      }
    } finally {
      setIsSaving(false);
    }
  };

  // Điều hướng chuyển bước có kiểm tra validation bước 1 & tự động cuộn tới mục còn thiếu
  const handleNextStep = async () => {
    const isValid = await validateStep1AndFocusFirstError({ requireCandidates: true });
    if (isValid) {
      setActiveStep(2);
      window.scrollTo({ top: 0, behavior: "smooth" });
    }
  };

  if (isEditing && isJobLoading) {
    return (
      <div className="mx-auto max-w-5xl py-12 text-center text-sm text-muted">
        Đang tải thông tin tin tuyển dụng...
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6 pb-12">
      {/* Nút quay lại & Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-border pb-4">
        <div className="flex items-center gap-3">
          <Button
            variant="ghost"
            size="sm"
            onClick={() => navigate("/hr/jobs")}
            leftIcon={<ArrowLeft className="h-4 w-4" />}
          >
            Danh sách tin
          </Button>
          <div>
            <h1 className="text-xl font-bold text-foreground">
              {isEditing ? "Chỉnh Sửa Tin Tuyển Dụng" : "Tạo Tin Tuyển Dụng Mới"}
            </h1>
            <p className="text-xs text-muted mt-0.5">
              {isEditing
                ? "Cập nhật nội dung JD và danh mục kỹ năng yêu cầu"
                : "Điền thông tin vị trí và các kỹ năng bắt buộc đối với ứng viên"}
            </p>
          </div>
        </div>

        {job && (
          <div className="flex items-center gap-2">
            <span className="text-xs text-muted">Trạng thái:</span>
            <JobStatusBadge status={job.status} />
          </div>
        )}
      </div>

      {/* Banners thông báo trạng thái */}
      {canDirectActivateStaffDraft && (
        <div className="p-4 rounded-xl border border-sky-200 bg-sky-50 flex items-start gap-3 text-sky-900">
          <ShieldCheck className="h-5 w-5 shrink-0 mt-0.5 text-sky-600" />
          <div className="text-sm">
            <p className="font-bold">
              Đề xuất JD Nội bộ từ Cán bộ vận hành ({editingProposalDetail?.createdByName || "Staff"}) — Chưa có chỉnh sửa
            </p>
            <p className="mt-1 text-xs text-sky-800 leading-relaxed">
              Nếu bạn đồng ý giữ nguyên nội dung, hãy nhấn{" "}
              <strong>Chấp nhận &amp; Kích hoạt JD Nội bộ</strong> để kích hoạt ngay và đồng bộ học viên vào đợt IOC.
              Nếu bạn <strong>chỉnh sửa</strong> bất kỳ thông tin nào (lương, phúc lợi, mô tả, ứng viên, kỹ năng...), hệ thống sẽ tự động chuyển sang bước{" "}
              <strong>Gửi lại Staff phê duyệt</strong>.
            </p>
          </div>
        </div>
      )}

      {requiresStaffReapproval && job?.status === "DRAFT" && (
        <div className="p-4 rounded-xl border border-amber-200 bg-amber-50 flex items-start gap-3 text-amber-900">
          <AlertTriangle className="h-5 w-5 shrink-0 mt-0.5 text-amber-600" />
          <div className="text-sm">
            <p className="font-bold">
              Bạn đã chỉnh sửa JD đề xuất từ Staff — Cần gửi lại Cán bộ vận hành phê duyệt
            </p>
            <p className="mt-1 text-xs text-amber-800 leading-relaxed">
              Do nội dung JD đã có thay đổi so với bản đề xuất gốc từ Staff, khi nhấn{" "}
              <strong>Gửi lại Staff phê duyệt JD</strong>, tin sẽ chuyển sang trạng thái Chờ duyệt để Cán bộ vận hành kiểm tra và kích hoạt đợt thực tập IOC.
            </p>
          </div>
        </div>
      )}

      {job?.status === "REJECTED" && (
        <div className="p-4 rounded-xl border border-rose-200 bg-rose-50 flex items-start gap-3 text-danger">
          <AlertCircle className="h-5 w-5 shrink-0 mt-0.5" />
          <div className="text-sm">
            <p className="font-bold">Tin tuyển dụng bị trả lại</p>
            <p className="mt-1 text-xs text-rose-900 leading-relaxed">
              Lý do bị trả lại:{" "}
              <strong>{job.rejectedReason || "Vui lòng xem lại nội dung tin và bổ sung thông tin chính xác."}</strong>
            </p>
          </div>
        </div>
      )}

      {job?.status === "PENDING" && (
        <div className="p-4 rounded-xl border border-amber-200 bg-amber-50 flex items-start gap-3 text-amber-800">
          <AlertTriangle className="h-5 w-5 shrink-0 mt-0.5" />
          <div className="text-sm">
            <p className="font-bold">Tin đang chờ duyệt, không thể chỉnh sửa</p>
            <p className="mt-1 text-xs text-amber-900 leading-relaxed">
              Tin tuyển dụng đang được Cán bộ tuyển sinh & hướng nghiệp (STAFF) kiểm tra. Trong thời gian này thông tin được đặt ở chế độ chỉ đọc.
            </p>
          </div>
        </div>
      )}

      {job?.status === "APPROVED" && isLockedPrivateApproved && (
        <div className="p-4 rounded-xl border border-indigo-200 bg-indigo-50 flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-indigo-900">
          <div className="flex items-start gap-3 text-sm">
            <Lock className="h-5 w-5 shrink-0 mt-0.5 text-indigo-600" />
            <div>
              <p className="font-bold">JD Nội bộ đã được phê duyệt — Khóa chỉnh sửa</p>
              <p className="mt-1 text-xs text-indigo-800 leading-relaxed">
                Sau khi phê duyệt, thông tin JD nội bộ và danh sách học viên không thể chỉnh sửa trực tiếp. Bạn có thể xem thông tin học viên, kỹ năng hoặc gửi đơn khiếu nại vi phạm tại trang chi tiết JD.
              </p>
            </div>
          </div>
          <Button
            variant="primary"
            size="sm"
            className="shrink-0"
            onClick={() => navigate(`/hr/jobs/${job.id}`)}
          >
            Xem chi tiết &amp; học viên
          </Button>
        </div>
      )}

      {job?.status === "APPROVED" && !isLockedPrivateApproved && (
        <div className="p-4 rounded-xl border border-emerald-200 bg-emerald-50 flex items-start gap-3 text-emerald-800">
          <CheckCircle2 className="h-5 w-5 shrink-0 mt-0.5" />
          <div className="text-sm">
            <p className="font-bold">Tin tuyển dụng đã được phê duyệt</p>
            <p className="mt-1 text-xs text-emerald-900 leading-relaxed">
              Lưu ý: Nếu bạn chỉnh sửa và bấm Lưu, tin sẽ tự động chuyển về trạng thái <strong>Chờ duyệt (PENDING)</strong> và cần được Cán bộ xem xét lại.
            </p>
          </div>
        </div>
      )}

      {job?.status === "CLOSED" && (
        <div className="p-4 rounded-xl border border-slate-200 bg-slate-100 flex items-start gap-3 text-slate-700">
          <Lock className="h-5 w-5 shrink-0 mt-0.5" />
          <div className="text-sm">
            <p className="font-bold">Tin tuyển dụng đã đóng</p>
            <p className="mt-1 text-xs text-slate-600 leading-relaxed">
              Tin này đã ngừng nhận hồ sơ và không thể chỉnh sửa lại.
            </p>
          </div>
        </div>
      )}

      {/* Thanh Stepper 2 bước */}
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
          <span>1. Thông tin chung</span>
        </button>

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
      </div>

      {/* Form Content */}
      <form onSubmit={(e) => e.preventDefault()}>
        {/* BƯỚC 1: THÔNG TIN CHUNG */}
        <div className={activeStep === 1 ? "block" : "hidden"}>
          <Card>
            <CardHeader>
              <CardTitle>Thông tin cơ bản về vị trí tuyển dụng</CardTitle>
            </CardHeader>

            <CardContent className="space-y-5">
              {/* Chọn phạm vi hiển thị: Công khai vs Nội bộ (Private JD) */}
              <div className="space-y-2">
                <label className="block text-sm font-semibold text-foreground">
                  Phạm vi hiển thị JD
                </label>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <button
                    type="button"
                    disabled={isReadOnly}
                    onClick={() => {
                      setVisibility("PUBLIC");
                      setPrivateFieldErrors({});
                    }}
                    className={cn(
                      "rounded-xl border p-3.5 text-left transition-all flex items-start gap-3 cursor-pointer disabled:opacity-60",
                      visibility === "PUBLIC"
                        ? "border-primary bg-red-50/50 ring-2 ring-primary/15"
                        : "border-border bg-surface hover:bg-slate-50"
                    )}
                  >
                    <Globe className={cn("h-5 w-5 shrink-0 mt-0.5", visibility === "PUBLIC" ? "text-primary" : "text-slate-400")} />
                    <div>
                      <p className="text-sm font-bold text-foreground">Công khai (Public)</p>
                      <p className="text-xs text-muted mt-0.5">
                        Hiển thị trên sàn việc làm sau khi Cán bộ duyệt để ứng viên tự ứng tuyển.
                      </p>
                    </div>
                  </button>

                  <button
                    type="button"
                    disabled={isReadOnly}
                    onClick={() => {
                      setVisibility("PRIVATE");
                      setValue("type", "INTERNSHIP", { shouldDirty: true });
                      setValue("level", "INTERN", { shouldDirty: true });
                      if (enrolledCandidates.length > 0) {
                        setValue("quantity", enrolledCandidates.length, { shouldDirty: true });
                      }
                    }}
                    className={cn(
                      "rounded-xl border p-3.5 text-left transition-all flex items-start gap-3 cursor-pointer disabled:opacity-60",
                      visibility === "PRIVATE"
                        ? "border-indigo-600 bg-indigo-50/60 ring-2 ring-indigo-500/20"
                        : "border-border bg-surface hover:bg-slate-50"
                    )}
                  >
                    <ShieldCheck className={cn("h-5 w-5 shrink-0 mt-0.5", visibility === "PRIVATE" ? "text-indigo-600" : "text-slate-400")} />
                    <div>
                      <p className="text-sm font-bold text-foreground">Nội bộ (Private — Thực tập IOC)</p>
                      <p className="text-xs text-muted mt-0.5">
                        Ẩn khỏi tìm kiếm công khai; gán Mentor, đợt IOC &amp; gửi Cán bộ vận hành (Staff) phê duyệt trước khi ghi danh học viên.
                      </p>
                    </div>
                  </button>
                </div>
              </div>

              {proposalDetail && (
                <div className="rounded-xl border border-indigo-200 bg-indigo-50/70 px-4 py-3 text-xs text-indigo-900 flex items-center justify-between gap-2">
                  <span>
                    Đang tạo JD nội bộ từ đề xuất của Mentor{" "}
                    <strong>{proposalDetail.mentorName || proposalDetail.mentorEmail}</strong> • Đợt{" "}
                    <strong>{proposalDetail.iocBatchId}</strong> ({proposalDetail.candidates.length} ứng viên).
                  </span>
                </div>
              )}

              {/* Cấu hình riêng cho JD Nội bộ (Private): Assign Mentor + Đợt IOC + Ứng viên tham gia */}
              {visibility === "PRIVATE" && (
                <div className="rounded-xl border border-indigo-200 bg-indigo-50/40 p-4 space-y-4">
                  <div className="flex items-center gap-2 text-indigo-950">
                    <UserCheck className="h-4 w-4 text-indigo-600" />
                    <h3 className="text-sm font-bold">Thiết lập Thực tập Nội bộ (Private JD &amp; IOC)</h3>
                  </div>

                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    {/* 1. Chọn Đợt thực tập IOC trước */}
                    <div className="space-y-1.5">
                      <label htmlFor="job-field-batch" className="block text-sm font-medium text-foreground">
                        1. Đợt thực tập IOC <span className="text-danger">*</span>
                      </label>
                      <select
                        id="job-field-batch"
                        disabled={isReadOnly}
                        value={activeBatchId}
                        onChange={(e) => {
                          const val = e.target.value;
                          setSelectedBatchId(val);
                          setValue("preferredBatch", val, { shouldDirty: true });
                          if (val.trim()) {
                            setPrivateFieldErrors((curr) => (curr.batch ? { ...curr, batch: undefined } : curr));
                          }
                          const found = iocBatchOptions.find((b) => b.id === val);
                          setIocBatchName(found ? found.name : val);
                          setSelectedTemplateId("");
                          setSelectedTemplateName("");
                          if (found) {
                            const wks = found.durationWeeks ?? calcInclusiveWeeks(found.startDate, found.endDate);
                            if (wks) {
                              setValue("durationWeeks", wks, { shouldDirty: true });
                            }
                            if (!isEditing && found.endDate) {
                              setValue("deadline", found.endDate.slice(0, 10), { shouldDirty: true });
                            }
                          }
                        }}
                        className={cn(
                          "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none disabled:bg-slate-50",
                          privateFieldErrors.batch
                            ? "border-danger ring-2 ring-danger/20 focus:border-danger"
                            : "border-border focus:border-primary"
                        )}
                      >
                        <option value="">-- Chọn đợt thực tập IOC trước --</option>
                        {iocBatchOptions.map((b) => {
                          const wks = b.durationWeeks ?? calcInclusiveWeeks(b.startDate, b.endDate);
                          return (
                            <option key={b.id} value={b.id}>
                              {b.id} — {b.name}
                              {wks ? ` (${wks} tuần)` : ""}
                            </option>
                          );
                        })}
                      </select>
                      {privateFieldErrors.batch && (
                        <p className="text-xs text-danger font-medium">{privateFieldErrors.batch}</p>
                      )}
                      {selectedIocBatchObj && (
                        <p className="text-[11px] text-indigo-700 font-medium">
                          Thời gian đợt:{" "}
                          {selectedIocBatchObj.startDate && selectedIocBatchObj.endDate
                            ? `${new Date(selectedIocBatchObj.startDate).toLocaleDateString("vi-VN")} → ${new Date(selectedIocBatchObj.endDate).toLocaleDateString("vi-VN")}`
                            : "Đang cập nhật"}{" "}
                          • Thời lượng tự động:{" "}
                          <strong>
                            {selectedIocBatchObj.durationWeeks ??
                              calcInclusiveWeeks(selectedIocBatchObj.startDate, selectedIocBatchObj.endDate) ??
                              12}{" "}
                            tuần
                          </strong>
                        </p>
                      )}
                    </div>

                    {/* 2. Assign Mentor phụ trách */}
                    <div className="space-y-1.5">
                      <label htmlFor="job-field-mentor" className="block text-sm font-medium text-foreground">
                        2. Assign Mentor phụ trách <span className="text-danger">*</span>
                      </label>
                      <select
                        id="job-field-mentor"
                        disabled={isReadOnly}
                        value={assignedMentorId}
                        onChange={(e) => {
                          const val = e.target.value;
                          setAssignedMentorId(val);
                          if (val) {
                            setPrivateFieldErrors((curr) => (curr.mentor ? { ...curr, mentor: undefined } : curr));
                          }
                        }}
                        className={cn(
                          "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none disabled:bg-slate-50",
                          privateFieldErrors.mentor
                            ? "border-danger ring-2 ring-danger/20 focus:border-danger"
                            : "border-border focus:border-primary"
                        )}
                      >
                        <option value="">-- Chọn Mentor phụ trách --</option>
                        {mentorOptions.map((m) => (
                          <option key={m.id} value={m.id}>
                            {m.fullName} ({m.email})
                          </option>
                        ))}
                      </select>
                      {privateFieldErrors.mentor && (
                        <p className="text-xs text-danger font-medium">{privateFieldErrors.mentor}</p>
                      )}
                    </div>
                  </div>

                  {/* 3. Chọn sẵn Mẫu đánh giá năng lực từ Đợt thực tập đã chọn */}
                  <div className="rounded-xl border border-indigo-200/80 bg-white p-3.5 space-y-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <label className="flex items-center gap-1.5 text-sm font-semibold text-indigo-950">
                        <ClipboardCheck className="h-4 w-4 text-indigo-600" />
                        3. Mẫu đánh giá năng lực theo Đợt thực tập (tùy chọn nạp sẵn tiêu chí)
                      </label>
                      {activeBatchId && (
                        <span className="text-[11px] font-medium text-indigo-700">
                          {loadingBatchTemplates
                            ? "Đang tải mẫu của đợt..."
                            : `${batchSpecificTemplates.length} mẫu riêng của đợt • ${globalFallbackTemplates.length} mẫu chuẩn chung`}
                        </span>
                      )}
                    </div>

                    {!activeBatchId ? (
                      <p className="text-xs text-slate-500">
                        Vui lòng chọn <strong>Đợt thực tập IOC</strong> ở mục 1 trước để hiển thị các mẫu khung đánh giá năng lực thuộc đợt đó.
                      </p>
                    ) : (
                      <>
                        <div className="flex flex-col sm:flex-row gap-2">
                          <select
                            disabled={isReadOnly || loadingBatchTemplates}
                            value={selectedTemplateId}
                            onChange={(e) => {
                              const tplId = e.target.value;
                              if (!tplId) {
                                setSelectedTemplateId("");
                                setSelectedTemplateName("");
                                return;
                              }
                              const tpl = batchEvaluationTemplates.find((t) => t.id === tplId);
                              if (!tpl) return;
                              setSelectedTemplateId(tpl.id);
                              setSelectedTemplateName(tpl.name);
                              // Tự động nạp ngay nếu JD chưa có tiêu chí nào
                              if (selectedSkills.length === 0) {
                                applyEvaluationTemplate(tpl, "replace");
                              }
                            }}
                            className="flex-1 h-10 px-3 text-sm rounded-lg border border-border bg-white text-foreground outline-none focus:border-primary disabled:bg-slate-50"
                          >
                            <option value="">-- Không chọn mẫu (tự chọn kỹ năng thủ công ở Bước 2) --</option>
                            {batchSpecificTemplates.length > 0 && (
                              <optgroup label={`Mẫu riêng của đợt ${activeBatchId}`}>
                                {batchSpecificTemplates.map((tpl) => (
                                  <option key={tpl.id} value={tpl.id}>
                                    [Đợt {activeBatchId}] {tpl.name} ({tpl.criteria?.length ?? 0} tiêu chí)
                                  </option>
                                ))}
                              </optgroup>
                            )}
                            {globalFallbackTemplates.length > 0 && (
                              <optgroup label="Mẫu chuẩn hệ thống dùng chung">
                                {globalFallbackTemplates.map((tpl) => (
                                  <option key={tpl.id} value={tpl.id}>
                                    [Chuẩn chung] {tpl.name} ({tpl.criteria?.length ?? 0} tiêu chí)
                                  </option>
                                ))}
                              </optgroup>
                            )}
                          </select>

                          {!isReadOnly && selectedTemplateObj && (
                            <div className="flex items-center gap-1.5 shrink-0">
                              <Button
                                type="button"
                                size="sm"
                                variant="primary"
                                leftIcon={<Sparkles className="h-3.5 w-3.5" />}
                                onClick={() => applyEvaluationTemplate(selectedTemplateObj, "replace")}
                              >
                                Nạp theo mẫu
                              </Button>
                              {selectedSkills.length > 0 && (
                                <Button
                                  type="button"
                                  size="sm"
                                  variant="outline"
                                  onClick={() => applyEvaluationTemplate(selectedTemplateObj, "merge")}
                                >
                                  Gộp thêm
                                </Button>
                              )}
                            </div>
                          )}
                        </div>

                        {selectedTemplateObj && (
                          <div className="rounded-lg bg-indigo-50/60 border border-indigo-100 p-2.5 space-y-2">
                            <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                              <span className="font-semibold text-indigo-950">
                                Tiêu chí trong mẫu ({selectedTemplateObj.criteria?.length ?? 0}):
                              </span>
                              <button
                                type="button"
                                onClick={() => setActiveStep(2)}
                                className="font-semibold text-indigo-700 hover:underline cursor-pointer"
                              >
                                Xem &amp; thêm tiêu chí khác ở Bước 2 ({selectedSkills.length} kỹ năng) →
                              </button>
                            </div>
                            <div className="flex flex-wrap gap-1.5">
                              {(selectedTemplateObj.criteria ?? []).map((c) => (
                                <span
                                  key={c.id}
                                  className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-white border border-indigo-200 text-[11px] text-indigo-900 font-medium"
                                >
                                  {c.skillName || c.skillCode}
                                  <span className="text-indigo-500">≥{c.minScore ?? 0}đ</span>
                                </span>
                              ))}
                            </div>
                          </div>
                        )}
                      </>
                    )}
                  </div>

                  {/* Multi-select Ứng viên ghi danh vào JD Private */}
                  <div
                    id="job-field-candidates"
                    className={cn(
                      "space-y-2 rounded-xl transition-all",
                      privateFieldErrors.candidates && "p-2.5 -m-2.5 border border-danger bg-rose-50/40 ring-2 ring-danger/15"
                    )}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <label htmlFor="job-field-candidates-search" className="flex items-center gap-1.5 text-sm font-medium text-foreground">
                        <Users className="h-4 w-4 text-indigo-600" />
                        Ứng viên tham gia JD &amp; Đợt thực tập ({enrolledCandidates.length}) <span className="text-danger">*</span>
                      </label>
                      {hiddenIneligibleCount > 0 && (
                        <span className="text-[11px] font-medium text-indigo-700 bg-white border border-indigo-200 rounded-full px-2.5 py-0.5">
                          Đã tự động lọc bỏ {hiddenIneligibleCount} ứng viên đã tham gia thực tập
                        </span>
                      )}
                    </div>

                    {enrolledCandidates.length > 0 && (
                      <div className="flex flex-wrap gap-1.5">
                        {enrolledCandidates.map((c) => (
                          <span
                            key={c.userId}
                            className="inline-flex items-center gap-1 rounded-full bg-indigo-100 border border-indigo-200 px-2.5 py-1 text-xs font-semibold text-indigo-900"
                          >
                            {c.fullName || c.email}
                            {!isReadOnly && (
                              <button
                                type="button"
                                onClick={() =>
                                  updateEnrolledCandidates((prev) => prev.filter((x) => x.userId !== c.userId))
                                }
                                className="hover:text-rose-600 cursor-pointer"
                              >
                                <X className="h-3 w-3" />
                              </button>
                            )}
                          </span>
                        ))}
                      </div>
                    )}

                    {!isReadOnly && (
                      <>
                        <div className="relative">
                          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                          <input
                            id="job-field-candidates-search"
                            type="text"
                            value={candidateSearch}
                            onChange={(e) => setCandidateSearch(e.target.value)}
                            placeholder="Tìm kiếm ứng viên chưa tham gia thực tập theo tên hoặc email..."
                            className="w-full h-9 pl-9 pr-3 text-sm rounded-lg border border-slate-200 bg-white outline-none focus:border-primary"
                          />
                        </div>
                        <div className="max-h-40 overflow-y-auto divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white">
                          {availableCandidateList.length === 0 ? (
                            <p className="p-3 text-xs text-slate-500 text-center">
                              {candidateSearch.trim()
                                ? "Không tìm thấy ứng viên chưa tham gia thực tập phù hợp với từ khóa."
                                : hiddenIneligibleCount > 0
                                  ? "Tất cả ứng viên hiện đã tham gia thực tập hoặc đang bị hạn chế."
                                  : "Chưa có ứng viên khả dụng."}
                            </p>
                          ) : (
                            availableCandidateList.slice(0, 50).map((cand) => {
                              const checked = enrolledCandidates.some((x) => x.userId === cand.userId);
                              const disabled = !cand.eligible && !checked;
                              return (
                                <label
                                  key={cand.userId}
                                  className={cn(
                                    "flex items-center justify-between px-3 py-2 text-xs gap-2",
                                    disabled ? "bg-slate-50/80 opacity-65 cursor-not-allowed" : "hover:bg-slate-50 cursor-pointer"
                                  )}
                                  title={cand.ineligibleReason || undefined}
                                >
                                  <div className="flex items-center gap-2 min-w-0">
                                    <input
                                      type="checkbox"
                                      checked={checked}
                                      disabled={disabled}
                                      onChange={() => {
                                        if (disabled) return;
                                        updateEnrolledCandidates((prev) =>
                                          checked
                                            ? prev.filter((x) => x.userId !== cand.userId)
                                            : [...prev, cand]
                                        );
                                      }}
                                      className="rounded border-slate-300 text-indigo-600 disabled:opacity-50"
                                    />
                                    <div className="min-w-0">
                                      <div className="flex items-center gap-2 truncate">
                                        <span className="font-semibold text-slate-800 truncate">
                                          {cand.fullName || cand.email}
                                        </span>
                                        {cand.email && (
                                          <span className="text-slate-500 truncate">{cand.email}</span>
                                        )}
                                      </div>
                                      {!cand.eligible && cand.ineligibleReason && (
                                        <p className="text-[10px] text-rose-600 truncate">{cand.ineligibleReason}</p>
                                      )}
                                    </div>
                                  </div>
                                  <div className="flex items-center gap-1.5 shrink-0">
                                    {!cand.eligible && (
                                      <span className="px-2 py-0.5 rounded bg-rose-50 text-rose-700 border border-rose-200 text-[10px] font-semibold">
                                        {cand.globalRevoked
                                          ? "Thu hồi quyền"
                                          : cand.batchSuspended
                                            ? "Đình chỉ đợt"
                                            : "Đang thực tập"}
                                      </span>
                                    )}
                                    {cand.classCode && (
                                      <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-600">
                                        {cand.classCode}
                                      </span>
                                    )}
                                  </div>
                                </label>
                              );
                            })
                          )}
                        </div>
                      </>
                    )}
                    {privateFieldErrors.candidates && (
                      <p className="text-xs text-danger font-medium">{privateFieldErrors.candidates}</p>
                    )}
                  </div>
                </div>
              )}

              {/* Tiêu đề & Vị trí */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <Input
                  id="job-field-title"
                  label="Tiêu đề tin tuyển dụng"
                  required
                  disabled={isReadOnly}
                  placeholder="Ví dụ: Lập trình viên Java Backend (Fresher / Junior)"
                  error={errors.title?.message}
                  {...register("title")}
                />

                <Input
                  id="job-field-position"
                  label="Vị trí tuyển dụng"
                  required
                  disabled={isReadOnly}
                  placeholder="Ví dụ: Backend Developer, Frontend Engineer..."
                  error={errors.position?.message}
                  {...register("position")}
                />
              </div>

              {/* Cấp bậc, Hình thức, Số lượng */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <div className="space-y-1.5">
                  <label htmlFor="job-field-level" className="block text-sm font-medium text-foreground">
                    Cấp bậc <span className="text-danger">*</span>
                  </label>
                  <select
                    id="job-field-level"
                    disabled={isReadOnly}
                    className={cn(
                      "w-full h-10 px-3 py-2 text-sm rounded-lg border bg-surface text-foreground outline-none disabled:bg-slate-50 disabled:cursor-not-allowed",
                      errors.level ? "border-danger focus:border-danger" : "border-border focus:border-primary"
                    )}
                    {...register("level")}
                  >
                    <option value="INTERN">Thực tập (Intern)</option>
                    <option value="FRESHER">Fresher</option>
                    <option value="JUNIOR">Junior</option>
                    <option value="MIDDLE">Middle</option>
                    <option value="SENIOR">Senior</option>
                  </select>
                  {errors.level && (
                    <p className="text-xs text-danger">{errors.level.message}</p>
                  )}
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="job-field-type" className="block text-sm font-medium text-foreground">
                    Hình thức làm việc <span className="text-danger">*</span>
                  </label>
                  <select
                    id="job-field-type"
                    disabled={isReadOnly || visibility === "PRIVATE"}
                    className={cn(
                      "w-full h-10 px-3 py-2 text-sm rounded-lg border bg-surface text-foreground outline-none disabled:bg-slate-50 disabled:cursor-not-allowed",
                      errors.type ? "border-danger focus:border-danger" : "border-border focus:border-primary"
                    )}
                    {...register("type")}
                  >
                    <option value="FULLTIME">Toàn thời gian (Full-time)</option>
                    <option value="PARTTIME">Bán thời gian (Part-time)</option>
                    <option value="INTERNSHIP">Thực tập (Internship)</option>
                  </select>
                  {visibility === "PRIVATE" && (
                    <p className="text-[11px] text-indigo-700">
                      Cố định Thực tập (Internship) cho JD Nội bộ IOC
                    </p>
                  )}
                  {errors.type && (
                    <p className="text-xs text-danger">{errors.type.message}</p>
                  )}
                </div>

                <div className="space-y-1">
                  <Input
                    id="job-field-quantity"
                    label="Số lượng tuyển"
                    type="number"
                    required
                    disabled={isReadOnly}
                    readOnly={visibility === "PRIVATE"}
                    min={1}
                    placeholder="1"
                    className={visibility === "PRIVATE" ? "bg-indigo-50/60 font-semibold text-indigo-900" : undefined}
                    error={errors.quantity?.message}
                    {...register("quantity", { valueAsNumber: true })}
                  />
                  {visibility === "PRIVATE" && (
                    <p className="text-[11px] text-indigo-700">
                      Tự động đồng bộ theo số ứng viên đã tích ({enrolledCandidates.length} người)
                    </p>
                  )}
                </div>
              </div>

              {visibility === "PUBLIC" && jobType === "INTERNSHIP" && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 rounded-xl border border-primary/20 bg-primary/5 p-4">
                  <Input
                    id="job-field-preferredBatch"
                    label="Đợt thực tập ưu tiên (IOC)"
                    disabled={isReadOnly}
                    placeholder="Ví dụ: IOC-2026-B1"
                    error={errors.preferredBatch?.message}
                    {...register("preferredBatch")}
                  />
                  <Input
                    id="job-field-durationWeeks"
                    label="Thời lượng thực tập (tuần)"
                    type="number"
                    disabled={isReadOnly}
                    min={1}
                    placeholder="Ví dụ: 12"
                    error={errors.durationWeeks?.message}
                    {...register("durationWeeks", { setValueAs: parseOptionalNumber })}
                  />
                </div>
              )}

              {/* Địa điểm, Chế độ làm việc */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <Input
                  id="job-field-city"
                  label="Tỉnh / Thành phố"
                  disabled={isReadOnly}
                  placeholder="Hà Nội, Đà Nẵng, TP. HCM..."
                  error={errors.city?.message}
                  {...register("city")}
                />

                <Input
                  id="job-field-address"
                  label="Địa chỉ làm việc"
                  disabled={isReadOnly}
                  placeholder="Tòa nhà, số nhà, tên đường..."
                  error={errors.address?.message}
                  {...register("address")}
                />

                <div className="space-y-1.5">
                  <label htmlFor="job-field-workMode" className="block text-sm font-medium text-foreground">
                    Chế độ làm việc <span className="text-danger">*</span>
                  </label>
                  <select
                    id="job-field-workMode"
                    disabled={isReadOnly}
                    className={cn(
                      "w-full h-10 px-3 py-2 text-sm rounded-lg border bg-surface text-foreground outline-none disabled:bg-slate-50 disabled:cursor-not-allowed",
                      errors.workMode ? "border-danger focus:border-danger" : "border-border focus:border-primary"
                    )}
                    {...register("workMode")}
                  >
                    <option value="ONSITE">Làm việc tại văn phòng (On-site)</option>
                    <option value="HYBRID">Linh hoạt (Hybrid)</option>
                    <option value="REMOTE">Làm từ xa (Remote)</option>
                  </select>
                  {errors.workMode && (
                    <p className="text-xs text-danger">{errors.workMode.message}</p>
                  )}
                </div>
              </div>

              {/* Mức lương, Hạn nộp */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <Input
                  id="job-field-salaryMin"
                  label="Lương tối thiểu (VNĐ)"
                  type="number"
                  min={0}
                  step={100000}
                  disabled={isReadOnly}
                  placeholder="Ví dụ: 3000000 (để trống nếu thỏa thuận)"
                  error={errors.salaryMin?.message}
                  {...register("salaryMin", { setValueAs: parseOptionalNumber })}
                />

                <Input
                  id="job-field-salaryMax"
                  label="Lương tối đa (VNĐ)"
                  type="number"
                  min={0}
                  step={100000}
                  disabled={isReadOnly}
                  placeholder="Ví dụ: 6000000 (để trống nếu thỏa thuận)"
                  error={errors.salaryMax?.message}
                  {...register("salaryMax", { setValueAs: parseOptionalNumber })}
                />

                <Input
                  id="job-field-deadline"
                  label="Hạn nộp hồ sơ"
                  type="date"
                  required
                  disabled={isReadOnly}
                  error={errors.deadline?.message}
                  {...register("deadline")}
                />
              </div>

              {/* Mô tả, Yêu cầu, Quyền lợi */}
              <div className="space-y-4 pt-2 border-t border-border-subtle">
                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">
                    Mô tả công việc
                  </label>
                  <textarea
                    rows={4}
                    disabled={isReadOnly}
                    placeholder="Chi tiết công việc cần làm, dự án tham gia..."
                    className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground outline-none focus:border-primary disabled:bg-slate-50 disabled:cursor-not-allowed"
                    {...register("description")}
                  />
                </div>

                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">
                    Yêu cầu ứng viên
                  </label>
                  <textarea
                    rows={4}
                    disabled={isReadOnly}
                    placeholder="Kiến thức chuyên môn, kinh nghiệm, thái độ..."
                    className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground outline-none focus:border-primary disabled:bg-slate-50 disabled:cursor-not-allowed"
                    {...register("requirements")}
                  />
                </div>

                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">
                    Quyền lợi & Đãi ngộ
                  </label>
                  <textarea
                    rows={3}
                    disabled={isReadOnly}
                    placeholder="Chế độ lương thưởng, bảo hiểm, đào tạo..."
                    className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground outline-none focus:border-primary disabled:bg-slate-50 disabled:cursor-not-allowed"
                    {...register("benefits")}
                  />
                </div>
              </div>

              {/* Nút chuyển sang bước 2 */}
              <div className="flex justify-end pt-4">
                <Button variant="primary" onClick={handleNextStep}>
                  Tiếp tục: Kỹ năng yêu cầu
                </Button>
              </div>
            </CardContent>
          </Card>
        </div>

        {/* BƯỚC 2: KỸ NĂNG YÊU CẦU */}
        {activeStep === 2 && (
          <div className="space-y-6">
            {visibility === "PRIVATE" && (
              <div className="rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-3 text-xs text-indigo-900 space-y-1.5">
                <div>
                  <strong>Lưu ý cho JD Nội bộ (Private):</strong> Toàn bộ kỹ năng bạn chọn bên dưới sẽ hiển thị trực tiếp
                  trên <strong>Form đánh giá kỹ năng của Mentor</strong> cho các ứng viên trong đợt thực tập IOC này.
                </div>
                {selectedTemplateName && (
                  <div className="flex flex-wrap items-center gap-2 pt-1 text-indigo-800">
                    <ClipboardCheck className="h-3.5 w-3.5 shrink-0" />
                    <span>
                      Đang áp dụng khung tiêu chí từ mẫu: <strong>{selectedTemplateName}</strong> (bạn có thể thêm mới, chỉnh điểm tối thiểu hoặc bỏ bớt tiêu chí bên dưới — không ảnh hưởng mẫu gốc).
                    </span>
                  </div>
                )}
              </div>
            )}
            <JobSkillPicker
              selectedSkills={selectedSkills}
              onChange={setSelectedSkills}
              readOnly={isReadOnly}
            />

            <div className="flex items-center justify-between pt-4 border-t border-border">
              <Button
                variant="outline"
                onClick={() => setActiveStep(1)}
                leftIcon={<ArrowLeft className="h-4 w-4" />}
              >
                Quay lại: Thông tin chung
              </Button>

              <div className="flex items-center gap-2">
                {!isReadOnly && (
                  <Button
                    variant="outline"
                    onClick={handleSaveDraft}
                    isLoading={isSaving}
                    leftIcon={<Save className="h-4 w-4" />}
                  >
                    Lưu nháp
                  </Button>
                )}

                {!isReadOnly && (!job || job.status === "DRAFT" || job.status === "REJECTED") && (
                  <Button
                    variant="primary"
                    onClick={handleSubmitForReview}
                    isLoading={isSaving}
                    leftIcon={<Send className="h-4 w-4" />}
                  >
                    {canDirectActivateStaffDraft
                      ? "Chấp nhận & Kích hoạt JD Nội bộ"
                      : requiresStaffReapproval
                        ? "Gửi lại Staff phê duyệt JD"
                        : visibility === "PRIVATE"
                          ? "Gửi Staff phê duyệt JD Nội bộ"
                          : "Gửi duyệt"}
                  </Button>
                )}
              </div>
            </div>
          </div>
        )}
      </form>

      {/* Thanh cố định bên dưới để lưu/gửi nhanh ở bất kỳ bước nào */}
      {!isReadOnly && activeStep === 1 && (
        <div className="flex items-center justify-end gap-3 pt-2">
          <Button
            variant="outline"
            onClick={handleSaveDraft}
            isLoading={isSaving}
            leftIcon={<Save className="h-4 w-4" />}
          >
            Lưu nháp
          </Button>

          {(!job || job.status === "DRAFT" || job.status === "REJECTED") && (
            <Button
              variant="primary"
              onClick={handleSubmitForReview}
              isLoading={isSaving}
              leftIcon={<Send className="h-4 w-4" />}
            >
              {canDirectActivateStaffDraft
                ? "Chấp nhận & Kích hoạt JD Nội bộ"
                : requiresStaffReapproval
                  ? "Gửi lại Staff phê duyệt JD"
                  : visibility === "PRIVATE"
                    ? "Gửi Staff phê duyệt JD Nội bộ"
                    : "Gửi duyệt"}
            </Button>
          )}
        </div>
      )}

      {/* Modal xác nhận lưu khi JD đang ở trạng thái APPROVED */}
      <Modal
        isOpen={isApprovedConfirmOpen}
        onClose={() => setIsApprovedConfirmOpen(false)}
        title="Xác nhận cập nhật tin tuyển dụng đã duyệt"
        description="Tin tuyển dụng này hiện đang ở trạng thái ĐÃ DUYỆT (APPROVED)."
        footer={
          <div className="flex items-center justify-end gap-2">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setIsApprovedConfirmOpen(false)}
              disabled={isSaving}
            >
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={isSaving}
              onClick={executeSaveDraft}
            >
              Tôi đồng ý lưu
            </Button>
          </div>
        }
      >
        <p className="text-sm text-foreground leading-relaxed">
          Sau khi lưu, tin sẽ tự động quay về trạng thái <strong>Chờ duyệt (PENDING)</strong> và cần được Cán bộ kiểm tra, phê duyệt lại trước khi tiếp tục hiển thị công khai.
        </p>
      </Modal>
    </div>
  );
}
