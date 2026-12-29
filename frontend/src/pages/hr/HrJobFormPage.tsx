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
  isBilateralProposal,
} from "../../api/endpoints/internalProposals.api";
import { ProposalDetailsSummary } from "../../components/ioc/ProposalDetailsSummary";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Card, CardHeader, CardTitle, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { JobSkillPicker, type SelectedSkillItem } from "../../components/hr/JobSkillPicker";
import { toCanonicalSkillCode } from "../../utils/skillUtils";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { JobStatusBadge } from "../../components/hr/JobStatusBadge";
import { useSmartBack } from "../../hooks/useSmartBack";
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
  const handleBack = useSmartBack(proposalIdParam ? "/hr/internal-proposals" : "/hr/jobs");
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
  const [visibility, setVisibility] = useState<JobVisibility>(initialVisibilityParam);
  const [proposalHydrated, setProposalHydrated] = useState(false);
  const [hydratedJobKey, setHydratedJobKey] = useState<string>("");
  const proposalResetRef = useRef<string | null>(null);

  const [activeStep, setActiveStep] = useState<1 | 2>(1);
  const [createdJobId, setCreatedJobId] = useState<string | null>(null);
  const [skillsOverride, setSkillsOverride] = useState<{
    version: number;
    items: SelectedSkillItem[];
  } | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [isApprovedConfirmOpen, setIsApprovedConfirmOpen] = useState(false);
  const [hrReviewComment, setHrReviewComment] = useState("");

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
      durationWeeks: undefined,
    },
  });
  const jobType = useWatch({ control, name: "type" });
  const watchedAllFormValues = useWatch({ control });

  // Tải thông tin đề xuất thực tập nội bộ (nếu đi từ /hr/internal-proposals)
  const { data: proposalDetail, dataUpdatedAt: proposalDataUpdatedAt } = useQuery({
    queryKey: ["internal-proposal-detail", proposalIdParam],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(proposalIdParam)).data ?? null,
    enabled: Boolean(proposalIdParam) && !isEditing,
    staleTime: 0,
    refetchOnMount: "always",
  });

  if (proposalDetail && !proposalHydrated && !isEditing) {
    setProposalHydrated(true);
    setVisibility("PRIVATE");
  }

  const proposalRevisionKey = proposalDetail
    ? `${proposalDetail.id}|${proposalDetail.revisionCount ?? 0}|${proposalDetail.updatedAt ?? ""}`
    : "";

  useEffect(() => {
    if (
      proposalDetail &&
      !isEditing &&
      proposalRevisionKey &&
      proposalResetRef.current !== proposalRevisionKey &&
      !isDirty
    ) {
      proposalResetRef.current = proposalRevisionKey;
      const draft = proposalDetail.jdDraft;
      const isBilateral = isBilateralProposal(proposalDetail);
      reset({
        title: draft?.title || (isBilateral && !draft ? "" : proposalDetail.title || ""),
        position: draft?.position || (isBilateral && !draft ? "" : proposalDetail.position || ""),
        level: draft?.level || "INTERN",
        type: "INTERNSHIP",
        quantity: draft?.quantity ?? Math.max(1, proposalDetail.candidates?.length || 1),
        city: draft?.city ?? "Hà Nội",
        address: draft?.address ?? "",
        workMode: draft?.workMode || "HYBRID",
        salaryMin: draft?.salaryMin ?? proposalDetail.salaryMin ?? undefined,
        salaryMax: draft?.salaryMax ?? proposalDetail.salaryMax ?? undefined,
        deadline: draft?.deadline || getDefaultDeadline(),
        description:
          draft?.description ??
          (proposalDetail.topicName && !isBilateral
            ? `Đề tài thực tập nội bộ IOC: ${proposalDetail.topicName}${proposalDetail.groupName ? ` (${proposalDetail.groupName})` : ""}.`
            : ""),
        requirements:
          draft?.requirements ??
          (isBilateral ? "" : "• Thực hiện đầy đủ nhiệm vụ thực tập IOC theo phân công của Mentor phụ trách."),
        benefits:
          draft?.benefits ??
          (isBilateral
            ? ""
            : "• Được Mentor hướng dẫn 1-1 và ghi nhận điểm đánh giá kỹ năng trực tiếp lên hồ sơ năng lực."),
        durationWeeks: proposalDetail.durationWeeks || 12,
      });
    }
  }, [proposalDetail, proposalRevisionKey, isEditing, isDirty, reset]);

  const isBilateralProposalMode = Boolean(
    !isEditing && proposalDetail && isBilateralProposal(proposalDetail)
  );

  // Tải thông tin JD khi sửa
  const {
    data: jobData,
    dataUpdatedAt: jobDataUpdatedAt,
    isLoading: isJobLoading,
    isError: isJobError,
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

  const defaultJobSkills = useMemo<SelectedSkillItem[]>(() => {
    if (job?.skills) {
      return job.skills.map((s) => ({
        skillId: s.skillId,
        skillCode: s.skillCode,
        skillName: s.skillName,
        required: s.required,
        minScore: s.minScore,
      }));
    }
    if (!isEditing && proposalDetail?.jdDraft?.skills?.length) {
      return proposalDetail.jdDraft.skills.map((s) => ({
        skillId: s.skillId,
        skillCode: s.skillCode ?? s.skillId,
        skillName: s.skillName ?? s.skillCode ?? s.skillId,
        required: s.required,
        minScore: s.minScore,
      }));
    }
    return [];
  }, [job, isEditing, proposalDetail]);

  const activeSkillsVersion = isEditing ? jobDataUpdatedAt : proposalDataUpdatedAt;

  const selectedSkills =
    skillsOverride && skillsOverride.version === activeSkillsVersion
      ? skillsOverride.items
      : defaultJobSkills;

  const setSelectedSkills = useCallback(
    (next: SetStateAction<SelectedSkillItem[]>) => {
      setSkillsOverride((prev) => {
        const current =
          prev && prev.version === activeSkillsVersion ? prev.items : defaultJobSkills;
        return {
          version: activeSkillsVersion,
          items: typeof next === "function" ? next(current) : next,
        };
      });
    },
    [activeSkillsVersion, defaultJobSkills]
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

  const hasBilateralChanges = useMemo(() => {
    if (!isBilateralProposalMode || !proposalDetail) return true;
    if (hrReviewComment.trim().length > 0) return true;
    const draft = proposalDetail.jdDraft;
    if (!draft) return true;
    const normStr = (v?: string | null) => (v ?? "").trim();
    const normNum = (v?: number | string | null) => {
      if (v == null || v === "") return null;
      const n = Number(v);
      return Number.isNaN(n) ? null : n;
    };
    const f = watchedAllFormValues;
    if (normStr(f.title) !== normStr(draft.title)) return true;
    if (normStr(f.position) !== normStr(draft.position)) return true;
    if ((f.level ?? draft.level ?? "INTERN") !== (draft.level ?? "INTERN")) return true;
    const initQty = draft.quantity ?? Math.max(1, proposalDetail.candidates?.length || 1);
    if (Number(f.quantity ?? initQty) !== Number(initQty)) return true;
    if (normStr(f.city) !== normStr(draft.city ?? "Hà Nội")) return true;
    if (normStr(f.address) !== normStr(draft.address ?? "")) return true;
    if ((f.workMode ?? draft.workMode ?? "HYBRID") !== (draft.workMode ?? "HYBRID")) return true;
    if (normNum(f.salaryMin) !== normNum(draft.salaryMin ?? proposalDetail.salaryMin)) return true;
    if (normNum(f.salaryMax) !== normNum(draft.salaryMax ?? proposalDetail.salaryMax)) return true;
    if (normStr(f.deadline) !== normStr(draft.deadline || getDefaultDeadline())) return true;
    if (normStr(f.description) !== normStr(draft.description ?? "")) return true;
    if (normStr(f.requirements) !== normStr(draft.requirements ?? "")) return true;
    if (normStr(f.benefits) !== normStr(draft.benefits ?? "")) return true;

    const sig = (list: Array<{ skillCode?: string | null; skillId: string; skillName?: string | null; required: boolean; minScore: number }>) =>
      list
        .map((s) => `${toCanonicalSkillCode(s.skillName || "", s.skillCode || s.skillId).toUpperCase()}:${s.required ? 1 : 0}:${Number(s.minScore ?? 0)}`)
        .sort()
        .join(";");
    return sig(selectedSkills) !== sig(draft.skills ?? []);
  }, [isBilateralProposalMode, proposalDetail, hrReviewComment, watchedAllFormValues, selectedSkills]);

  const canConfirmBilateralDirectly = Boolean(
    isBilateralProposalMode &&
      proposalDetail &&
      proposalDetail.awaitingParty === "HR" &&
      !proposalDetail.createdJobId &&
      !hasBilateralChanges &&
      proposalDetail.iocBatchId?.trim() &&
      proposalDetail.mentorId &&
      (proposalDetail.candidates?.length ?? 0) > 0 &&
      proposalDetail.jdDraft?.title?.trim() &&
      proposalDetail.jdDraft?.position?.trim() &&
      proposalDetail.jdDraft?.deadline &&
      proposalDetail.jdDraft?.skills?.some((s) => s.required)
  );

  // Điền dữ liệu vào form khi đã tải xong (không ghi đè khi người dùng đang sửa)
  const nextJobHydrationKey = job ? `${job.id}|${job.updatedAt || ""}|${job.status || ""}` : "";
  if (job && !isDirty && nextJobHydrationKey && hydratedJobKey !== nextJobHydrationKey) {
    setHydratedJobKey(nextJobHydrationKey);
    setVisibility(job.visibility === "PRIVATE" ? "PRIVATE" : "PUBLIC");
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
        durationWeeks: job.durationWeeks != null ? Number(job.durationWeeks) : undefined,
      });
    }
  }, [job, isDirty, reset]);

  // Kiểm tra trạng thái chỉ đọc (khóa sửa riêng đối với JD Nội bộ đã phê duyệt)
  const isLockedPrivateApproved = job?.visibility === "PRIVATE" && job?.status === "APPROVED";
  const isReadOnly =
    job?.status === "PENDING" ||
    job?.status === "CLOSED" ||
    job?.status === "EXPIRED" ||
    isLockedPrivateApproved;

  // Hàm lưu dữ liệu chung (tạo mới kèm skills/activateImmediately hoặc sửa kèm skills)
  const saveJobData = async (
    formValues: JobFormValues,
    options?: { activateImmediately?: boolean }
  ): Promise<{ id: string; status: JobResponse["status"] } | null> => {
    const effectiveType = visibility === "PRIVATE" ? "INTERNSHIP" : formValues.type;
    const resolvedDurationWeeks =
      effectiveType === "INTERNSHIP" &&
      formValues.durationWeeks != null &&
      !isNaN(formValues.durationWeeks) &&
      formValues.durationWeeks >= 1
        ? formValues.durationWeeks
        : undefined;
    const payload: CreateJobDto = {
      title: formValues.title.trim(),
      position: formValues.position.trim(),
      level: formValues.level,
      type: effectiveType,
      quantity: formValues.quantity,
      city: formValues.city?.trim() || undefined,
      address: formValues.address?.trim() || undefined,
      workMode: formValues.workMode,
      salaryMin: formValues.salaryMin != null && !Number.isNaN(formValues.salaryMin) && formValues.salaryMin >= 0 ? formValues.salaryMin : undefined,
      salaryMax: formValues.salaryMax != null && !Number.isNaN(formValues.salaryMax) && formValues.salaryMax >= 0 ? formValues.salaryMax : undefined,
      deadline: formValues.deadline,
      description: formValues.description?.trim() || undefined,
      requirements: formValues.requirements?.trim() || undefined,
      benefits: formValues.benefits?.trim() || undefined,
      durationWeeks: resolvedDurationWeeks,
      visibility,
      ...(visibility === "PRIVATE" && !isEditing && proposalDetail
        ? {
            proposalId: proposalIdParam,
            assignedMentorId: proposalDetail.mentorId || undefined,
            assignedMentorEmail: proposalDetail.mentorEmail || undefined,
            assignedMentorName: proposalDetail.mentorName || undefined,
            iocBatchId: proposalDetail.iocBatchId || undefined,
            iocBatchName: proposalDetail.iocBatchName || proposalDetail.iocBatchId || undefined,
            enrolledCandidateIds: (proposalDetail.candidates || []).map((c) => c.userId),
          }
        : {}),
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
  const validateStep1AndFocusFirstError = useCallback(async (): Promise<boolean> => {
    const orderedErrors: Array<{ elementId: string; focusId?: string; message: string }> = [];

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
  }, [getValues, trigger, activeStep, scrollToAndFocusField]);

  // Nút "Lưu nháp"
  const handleSaveDraft = async () => {
    if (isSaving || isReadOnly) return;
    const isValid = await validateStep1AndFocusFirstError();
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
        navigate(`/hr/jobs/${saved.id}/edit`, { replace: true });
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
    if (isSaving || isReadOnly) return;
    const isValid = await validateStep1AndFocusFirstError();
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
      const skillItems = selectedSkills.map((s) => ({
        skillId: toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId),
        required: s.required,
        minScore: s.minScore,
      }));

      if (canConfirmBilateralDirectly && proposalDetail) {
        const res = await internalProposalsApi.confirmProposal(proposalDetail.id);
        if (res.data) {
          queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
        }
        queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
        queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", proposalDetail.id] });
        toast.success("Đã xác nhận giữ nguyên thông tin và tạo JD Nội bộ mới thành công!");
        navigate("/hr/internal-proposals");
        return;
      }

      // Luồng handshake 2 chiều HR <-> Staff (không tạo Job chính thức trước khi hai bên chốt xong)
      if (isBilateralProposalMode && proposalDetail) {
        const res = await internalProposalsApi.reviewProposalByHr(proposalDetail.id, {
          title: values.title.trim(),
          position: values.position.trim(),
          level: values.level,
          quantity: values.quantity,
          city: values.city?.trim() || undefined,
          address: values.address?.trim() || undefined,
          workMode: values.workMode,
          salaryMin:
            values.salaryMin != null && !Number.isNaN(values.salaryMin) && values.salaryMin >= 0
              ? values.salaryMin
              : undefined,
          salaryMax:
            values.salaryMax != null && !Number.isNaN(values.salaryMax) && values.salaryMax >= 0
              ? values.salaryMax
              : undefined,
          deadline: values.deadline,
          description: values.description?.trim() || undefined,
          requirements: values.requirements?.trim() || undefined,
          benefits: values.benefits?.trim() || undefined,
          skills: skillItems,
          comment: hrReviewComment.trim() || undefined,
        });
        if (res.data) {
          queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
        }
        queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", proposalDetail.id] });
        toast.success("Đã gửi nội dung JD sang Cán bộ vận hành (Staff) kiểm tra và xác nhận!");
        navigate("/hr/internal-proposals");
        return;
      }

      const isNewPrivateProposal =
        !id && !createdJobId && visibility === "PRIVATE" && !proposalDetail;
      if (isNewPrivateProposal) {
        const res = await internalProposalsApi.createHrPrivateJdProposal({
          title: values.title.trim(),
          position: values.position.trim(),
          level: values.level,
          quantity: values.quantity,
          city: values.city?.trim() || undefined,
          address: values.address?.trim() || undefined,
          workMode: values.workMode,
          salaryMin:
            values.salaryMin != null && !Number.isNaN(values.salaryMin) && values.salaryMin >= 0
              ? values.salaryMin
              : undefined,
          salaryMax:
            values.salaryMax != null && !Number.isNaN(values.salaryMax) && values.salaryMax >= 0
              ? values.salaryMax
              : undefined,
          deadline: values.deadline,
          description: values.description?.trim() || undefined,
          requirements: values.requirements?.trim() || undefined,
          benefits: values.benefits?.trim() || undefined,
          skills: skillItems,
        });
        if (res.data) {
          queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
        }
        queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
        toast.success(
          "Đã gửi đề xuất JD Nội bộ tới Cán bộ vận hành (Staff). Sau khi Staff chọn Đợt IOC, Giảng viên, Ứng viên và hai bên xác nhận, JD sẽ được tạo & kích hoạt!"
        );
        navigate("/hr/internal-proposals");
        return;
      }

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
    const isValid = await validateStep1AndFocusFirstError();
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

  if (isEditing && (isJobError || !job)) {
    return (
      <div className="mx-auto max-w-2xl space-y-4 py-16 text-center">
        <AlertCircle className="mx-auto h-12 w-12 text-danger" />
        <h2 className="text-lg font-semibold text-foreground">
          Không thể truy cập tin tuyển dụng
        </h2>
        <p className="text-xs text-muted">
          Tin không tồn tại hoặc thuộc quyền quản lý của tài khoản HR khác.
        </p>
        <div className="flex justify-center gap-2">
          <Button variant="outline" size="sm" onClick={handleBack}>
            Quay lại
          </Button>
          <Button variant="primary" size="sm" onClick={() => void refetch()}>
            Thử lại
          </Button>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl space-y-4 pb-6">
      {/* Nút quay lại & Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-border pb-3">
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
            onClick={() => navigate(`/hr/jobs/${job.id}`, { replace: true })}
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

      {job?.status === "EXPIRED" && (
        <div className="p-4 rounded-xl border border-amber-200 bg-amber-50 flex items-start gap-3 text-amber-800">
          <Lock className="h-5 w-5 shrink-0 mt-0.5" />
          <div className="text-sm">
            <p className="font-bold">Tin tuyển dụng đã hết hạn</p>
            <p className="mt-1 text-xs text-amber-700 leading-relaxed">
              Tin này đã quá hạn nộp hồ sơ (EXPIRED) và chỉ được phép xem, không thể chỉnh sửa hoặc gửi duyệt lại.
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
                    disabled={isReadOnly || isBilateralProposalMode}
                    onClick={() => {
                      setVisibility("PUBLIC");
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
                        Ẩn khỏi tìm kiếm công khai; Cán bộ vận hành (Staff) sẽ chọn đợt thực tập IOC, giảng viên &amp; danh sách ứng viên khi phê duyệt.
                      </p>
                    </div>
                  </button>
                </div>
              </div>

              {proposalDetail && (
                <div className="space-y-3">
                  <ProposalDetailsSummary
                    proposal={proposalDetail}
                    showCompanyAndHr={false}
                    showInternship={true}
                    showJd={false}
                    highlightReadOnlyInternship={true}
                  />
                  {isBilateralProposalMode && (
                    <div className="space-y-1.5 rounded-xl border border-sky-200 bg-sky-50/40 p-3.5">
                      <label className="block text-xs font-semibold text-sky-950">
                        Ghi chú phản hồi gửi lại Staff cùng đề xuất JD (tùy chọn)
                      </label>
                      <textarea
                        rows={2}
                        value={hrReviewComment}
                        onChange={(e) => setHrReviewComment(e.target.value)}
                        placeholder="VD: Bên HR đã bổ sung mô tả công việc và điều chỉnh mức trợ cấp, nhờ Staff xem lại giúp..."
                        className="w-full rounded-lg border border-sky-200 bg-white px-3 py-2 text-sm outline-none focus:border-sky-500"
                      />
                    </div>
                  )}
                </div>
              )}

              {visibility === "PRIVATE" && !proposalDetail && (
                <div className="rounded-xl border border-indigo-200 bg-indigo-50/40 px-4 py-3 text-xs text-indigo-900">
                  {job && (job.iocBatchId || job.assignedMentorName || (job.enrolledCandidates?.length ?? 0) > 0) ? (
                    <span>
                      Thông tin thực tập nội bộ do Staff thiết lập:{" "}
                      {job.iocBatchId ? (
                        <>
                          Đợt <strong>{job.iocBatchId}</strong>
                          {" • "}
                        </>
                      ) : null}
                      {job.assignedMentorName || job.assignedMentorEmail ? (
                        <>
                          Giảng viên: <strong>{job.assignedMentorName || job.assignedMentorEmail}</strong>
                          {" • "}
                        </>
                      ) : null}
                      <strong>{job.enrolledCandidates?.length ?? 0}</strong> ứng viên tham gia (chỉ Staff có quyền thay đổi).
                    </span>
                  ) : (
                    <span>
                      Sau khi bạn tạo và gửi duyệt JD Nội bộ, <strong>Cán bộ vận hành (Staff)</strong> sẽ chọn Đợt thực tập IOC, Giảng viên phụ trách và Danh sách ứng viên trước khi kích hoạt.
                    </span>
                  )}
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
                    min={1}
                    placeholder="1"
                    error={errors.quantity?.message}
                    {...register("quantity", { valueAsNumber: true })}
                  />
                </div>
              </div>

              {visibility === "PUBLIC" && jobType === "INTERNSHIP" && (
                <div className="rounded-xl border border-primary/20 bg-primary/5 p-4">
                  <div className="max-w-sm">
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
                {!isReadOnly && !isBilateralProposalMode && (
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
                      : canConfirmBilateralDirectly
                        ? "Không đổi • Xác nhận tạo JD"
                        : isBilateralProposalMode
                          ? "Gửi JD tới Staff xác nhận"
                          : requiresStaffReapproval
                            ? "Gửi lại Staff phê duyệt JD"
                            : visibility === "PRIVATE"
                              ? "Gửi đề xuất JD tới Staff"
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
          {!isBilateralProposalMode && (
            <Button
              variant="outline"
              onClick={handleSaveDraft}
              isLoading={isSaving}
              leftIcon={<Save className="h-4 w-4" />}
            >
              Lưu nháp
            </Button>
          )}

          {(!job || job.status === "DRAFT" || job.status === "REJECTED") && (
            <Button
              variant="primary"
              onClick={handleSubmitForReview}
              isLoading={isSaving}
              leftIcon={<Send className="h-4 w-4" />}
            >
              {canDirectActivateStaffDraft
                ? "Chấp nhận & Kích hoạt JD Nội bộ"
                : canConfirmBilateralDirectly
                  ? "Không đổi • Xác nhận tạo JD"
                  : isBilateralProposalMode
                    ? "Gửi JD tới Staff xác nhận"
                    : requiresStaffReapproval
                      ? "Gửi lại Staff phê duyệt JD"
                      : visibility === "PRIVATE"
                        ? "Gửi đề xuất JD tới Staff"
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
