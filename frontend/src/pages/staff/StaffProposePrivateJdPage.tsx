import { useState, useMemo, useCallback, type SetStateAction } from "react";
import { useNavigate } from "react-router-dom";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  Building2,
  ClipboardCheck,
  FileText,
  Layers,
  Loader2,
  Search,
  Send,
  ShieldCheck,
  Sparkles,
  UserCheck,
  Users,
  X,
} from "lucide-react";
import { toast } from "sonner";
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
import { JobSkillPicker, type SelectedSkillItem } from "../../components/hr/JobSkillPicker";
import { toCanonicalSkillCode } from "../../utils/skillUtils";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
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

const staffProposalSchema = z
  .object({
    title: z
      .string()
      .trim()
      .min(1, "Tiêu đề JD không được để trống")
      .max(255, "Tiêu đề không được vượt quá 255 ký tự"),
    position: z
      .string()
      .trim()
      .min(1, "Vị trí tuyển dụng không được để trống")
      .max(255, "Vị trí không được vượt quá 255 ký tự"),
    level: z.enum(["INTERN", "FRESHER", "JUNIOR", "MIDDLE", "SENIOR"] as const, {
      message: "Vui lòng chọn cấp bậc",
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
    salaryMin: z.number({ message: "Mức lương tối thiểu phải là số" }).min(0, "Mức lương tối thiểu không được âm").optional().nullable(),
    salaryMax: z.number({ message: "Mức lương tối đa phải là số" }).min(0, "Mức lương tối đa không được âm").optional().nullable(),
    deadline: z
      .string()
      .min(1, "Hạn nộp hồ sơ không được để trống")
      .refine((val) => {
        if (!val) return false;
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
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [companyId, setCompanyId] = useState("");
  const [targetHrId, setTargetHrId] = useState("");
  const [selectedBatchId, setSelectedBatchId] = useState("");
  const [iocBatchName, setIocBatchName] = useState("");
  const [assignedMentorId, setAssignedMentorId] = useState("");
  const [selectedTemplateId, setSelectedTemplateId] = useState("");
  const [selectedTemplateName, setSelectedTemplateName] = useState("");
  const [enrolledCandidates, setEnrolledCandidates] = useState<CandidateLookupDto[]>([]);
  const [candidateSearch, setCandidateSearch] = useState("");
  const [selectedSkills, setSelectedSkills] = useState<SelectedSkillItem[]>([]);
  const [customErrors, setCustomErrors] = useState<CustomFieldErrors>({});

  const [activeStep, setActiveStep] = useState<1 | 2>(1);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const {
    register,
    getValues,
    setValue,
    trigger,
    formState: { errors },
  } = useForm<StaffProposalFormValues>({
    resolver: zodResolver(staffProposalSchema),
    defaultValues: {
      title: "",
      position: "",
      level: "INTERN",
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
      message: "",
    },
  });

  // 1. Danh sách doanh nghiệp đang hoạt động
  const { data: companies = [], isLoading: loadingCompanies } = useQuery({
    queryKey: ["staff-propose-companies"],
    queryFn: async () => (await internalProposalsApi.listActiveCompanies()).data ?? [],
  });

  // 2. Danh sách tài khoản HR thuộc công ty đã chọn
  const { data: companyHrs = [], isFetching: loadingCompanyHrs } = useQuery({
    queryKey: ["staff-propose-company-hrs", companyId],
    queryFn: async () => (await internalProposalsApi.listCompanyHrAccounts(companyId)).data ?? [],
    enabled: Boolean(companyId),
  });

  const activeCompanyHrs = useMemo(
    () => companyHrs.filter((hr) => !hr.locked),
    [companyHrs]
  );

  // 3. Danh sách đợt thực tập IOC & Mentor
  const { data: iocBatchOptions = [] } = useQuery({
    queryKey: ["staff-propose-ioc-batches"],
    queryFn: async () => (await internalProposalsApi.listIocBatches()).data ?? [],
  });

  const { data: mentorOptions = [] } = useQuery({
    queryKey: ["staff-propose-mentors"],
    queryFn: async () => (await internalProposalsApi.listMentors()).data ?? [],
  });

  const selectedIocBatchObj = useMemo(
    () => iocBatchOptions.find((b) => b.id === selectedBatchId) ?? null,
    [iocBatchOptions, selectedBatchId]
  );

  // 4. Mẫu đánh giá năng lực theo đợt IOC
  const { data: batchEvaluationTemplates = [], isLoading: loadingBatchTemplates } = useQuery({
    queryKey: ["staff-propose-batch-templates", selectedBatchId],
    queryFn: () => evaluationApi.getTemplates(undefined, "INTERNSHIP", selectedBatchId || undefined, true),
    enabled: Boolean(selectedBatchId),
  });

  const { batchSpecificTemplates, globalFallbackTemplates } = useMemo(() => {
    const batchKey = selectedBatchId.trim().toLowerCase();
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
  }, [batchEvaluationTemplates, selectedBatchId]);

  const selectedTemplateObj = useMemo(
    () => batchEvaluationTemplates.find((t) => t.id === selectedTemplateId) ?? null,
    [batchEvaluationTemplates, selectedTemplateId]
  );

  // 5. Danh sách ứng viên đủ điều kiện (tự động lọc bỏ người đã tham gia thực tập)
  const { data: rawCandidateEligibility = [], isFetching: loadingCandidates } = useQuery({
    queryKey: ["staff-propose-candidate-eligibility", selectedBatchId, candidateSearch],
    queryFn: async () =>
      (
        await internalProposalsApi.listCandidateEligibility({
          batchId: selectedBatchId || undefined,
          keyword: candidateSearch,
        })
      ).data ?? [],
  });

  const { availableCandidateList, hiddenIneligibleCount } = useMemo(() => {
    const deduped = new Map<string, CandidateEligibilityDto>();
    for (const c of rawCandidateEligibility) {
      const key = c.email?.trim().toLowerCase() || c.userId;
      if (!deduped.has(key)) deduped.set(key, c);
    }
    const selectedIds = new Set(enrolledCandidates.map((x) => x.userId));
    const available: CandidateEligibilityDto[] = [];
    let hidden = 0;
    for (const cand of deduped.values()) {
      if ((cand.eligible && !cand.hasActiveInternship) || selectedIds.has(cand.userId)) {
        available.push(cand);
      } else {
        hidden += 1;
      }
    }
    return { availableCandidateList: available, hiddenIneligibleCount: hidden };
  }, [rawCandidateEligibility, enrolledCandidates]);

  const updateEnrolledCandidates = useCallback(
    (updater: (prev: CandidateLookupDto[]) => CandidateLookupDto[]) => {
      setEnrolledCandidates((prev) => {
        const next = updater(prev);
        setValue("quantity", Math.max(1, next.length), { shouldDirty: true, shouldValidate: true });
        if (next.length > 0) {
          setCustomErrors((curr) => (curr.candidates ? { ...curr, candidates: undefined } : curr));
        }
        return next;
      });
    },
    [setValue]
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
  }, []);

  const validateStep1AndFocusFirstError = useCallback(async (): Promise<boolean> => {
    const nextCustom: CustomFieldErrors = {};
    const orderedErrors: Array<{ elementId: string; focusId?: string; message: string }> = [];

    if (!companyId) {
      const msg = "Vui lòng chọn Công ty tiếp nhận trước";
      nextCustom.company = msg;
      orderedErrors.push({ elementId: "staff-jd-company", message: msg });
    }
    if (!targetHrId) {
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

    const zodValid = await trigger();
    if (!zodValid) {
      const parsed = staffProposalSchema.safeParse(getValues());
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
    companyId,
    targetHrId,
    selectedBatchId,
    assignedMentorId,
    enrolledCandidates.length,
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
    if (isSubmitting) return;
    const ok = await validateStep1AndFocusFirstError();
    if (!ok) return;

    const hasRequiredSkill = selectedSkills.some((s) => s.required);
    if (!hasRequiredSkill) {
      setActiveStep(2);
      toast.error("Cần chọn ít nhất 1 kỹ năng bắt buộc ở Bước 2 để gửi đề xuất JD Nội bộ");
      return;
    }

    const values = getValues();
    const resolvedDurationWeeks =
      selectedIocBatchObj?.durationWeeks ??
      calcInclusiveWeeks(selectedIocBatchObj?.startDate, selectedIocBatchObj?.endDate) ??
      12;

    try {
      setIsSubmitting(true);
      await internalProposalsApi.createStaffPrivateJdProposal({
        companyId,
        targetHrId,
        title: values.title.trim(),
        position: values.position.trim(),
        level: values.level,
        quantity: Math.max(1, enrolledCandidates.length),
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
        description: values.description?.trim() || undefined,
        requirements: values.requirements?.trim() || undefined,
        benefits: values.benefits?.trim() || undefined,
        deadline: values.deadline,
        iocBatchId: selectedBatchId.trim(),
        iocBatchName: iocBatchName.trim() || selectedIocBatchObj?.name || selectedBatchId.trim(),
        durationWeeks: resolvedDurationWeeks,
        assignedMentorId,
        evaluationTemplateId: selectedTemplateId || undefined,
        evaluationTemplateName: selectedTemplateId ? selectedTemplateName || undefined : undefined,
        enrolledCandidateIds: enrolledCandidates.map((c) => c.userId),
        skills: selectedSkills.map((s) => ({
          skillId: toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId),
          required: s.required,
          minScore: s.minScore,
        })),
        message: values.message?.trim() || undefined,
      });

      const chosenHr = companyHrs.find((h) => h.id === targetHrId);
      toast.success(
        `Đã gửi đề xuất JD Nội bộ tới HR ${chosenHr?.fullName || chosenHr?.email || ""} thành công! Khi HR xác nhận, hệ thống sẽ tự động kích hoạt và ghi danh học viên vào đợt IOC.`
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
            onClick={() => navigate("/staff/internal-proposals")}
            leftIcon={<ArrowLeft className="h-4 w-4" />}
          >
            Đề xuất đã gửi
          </Button>
          <div>
            <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
              <ShieldCheck className="h-5 w-5 text-indigo-600" />
              Đề xuất JD Nội bộ (Private IOC) gửi Doanh nghiệp
            </h1>
            <p className="text-xs text-muted mt-0.5">
              Chọn Công ty &amp; tài khoản HR tiếp nhận, thiết lập đợt IOC, Mentor, ứng viên và kỹ năng — HR sẽ xem xét, trao đổi và xác nhận kích hoạt.
            </p>
          </div>
        </div>
      </div>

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
          <span>1. Công ty, HR &amp; Thông tin JD</span>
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

      <form onSubmit={(e) => e.preventDefault()}>
        <div className={activeStep === 1 ? "block" : "hidden"}>
          <Card>
            <CardHeader>
              <CardTitle>Thông tin đề xuất JD Nội bộ gửi Doanh nghiệp</CardTitle>
            </CardHeader>

            <CardContent className="space-y-5">
              {/* KHỐI MỚI DÀNH RIÊNG CHO STAFF: CHỌN CÔNG TY -> LỌC TOÀN BỘ HR CỦA CÔNG TY ĐÓ */}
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

              {/* KHỐI THIẾT LẬP THỰC TẬP NỘI BỘ (GIỐNG BÊN HR) */}
              <div className="rounded-xl border border-indigo-200 bg-indigo-50/40 p-4 space-y-4">
                <div className="flex items-center gap-2 text-indigo-950">
                  <UserCheck className="h-4 w-4 text-indigo-600" />
                  <h3 className="text-sm font-bold">Thiết lập Thực tập Nội bộ (Private JD &amp; IOC)</h3>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="space-y-1.5">
                    <label htmlFor="staff-jd-batch" className="block text-sm font-medium text-foreground">
                      1. Đợt thực tập IOC <span className="text-danger">*</span>
                    </label>
                    <select
                      id="staff-jd-batch"
                      value={selectedBatchId}
                      onChange={(e) => {
                        const val = e.target.value;
                        setSelectedBatchId(val);
                        if (val.trim()) {
                          setCustomErrors((curr) => ({ ...curr, batch: undefined }));
                        }
                        const found = iocBatchOptions.find((b) => b.id === val);
                        setIocBatchName(found ? found.name : val);
                        setSelectedTemplateId("");
                        setSelectedTemplateName("");
                        if (found?.endDate) {
                          setValue("deadline", found.endDate.slice(0, 10), { shouldDirty: true });
                        }
                      }}
                      className={cn(
                        "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none",
                        customErrors.batch
                          ? "border-danger ring-2 ring-danger/20"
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
                    {customErrors.batch && (
                      <p className="text-xs text-danger font-medium">{customErrors.batch}</p>
                    )}
                    {selectedIocBatchObj && (
                      <p className="text-[11px] text-indigo-700 font-medium">
                        Thời gian đợt:{" "}
                        {selectedIocBatchObj.startDate && selectedIocBatchObj.endDate
                          ? `${new Date(selectedIocBatchObj.startDate).toLocaleDateString("vi-VN")} → ${new Date(selectedIocBatchObj.endDate).toLocaleDateString("vi-VN")}`
                          : "Đang cập nhật"}{" "}
                        • Thời lượng:{" "}
                        <strong>
                          {selectedIocBatchObj.durationWeeks ??
                            calcInclusiveWeeks(selectedIocBatchObj.startDate, selectedIocBatchObj.endDate) ??
                            12}{" "}
                          tuần
                        </strong>
                      </p>
                    )}
                  </div>

                  <div className="space-y-1.5">
                    <label htmlFor="staff-jd-mentor" className="block text-sm font-medium text-foreground">
                      2. Assign Mentor phụ trách <span className="text-danger">*</span>
                    </label>
                    <select
                      id="staff-jd-mentor"
                      value={assignedMentorId}
                      onChange={(e) => {
                        const val = e.target.value;
                        setAssignedMentorId(val);
                        if (val) {
                          setCustomErrors((curr) => ({ ...curr, mentor: undefined }));
                        }
                      }}
                      className={cn(
                        "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none",
                        customErrors.mentor
                          ? "border-danger ring-2 ring-danger/20"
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
                    {customErrors.mentor && (
                      <p className="text-xs text-danger font-medium">{customErrors.mentor}</p>
                    )}
                  </div>
                </div>

                {/* Mẫu đánh giá năng lực theo Đợt thực tập */}
                <div className="rounded-xl border border-indigo-200/80 bg-white p-3.5 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <label className="flex items-center gap-1.5 text-sm font-semibold text-indigo-950">
                      <ClipboardCheck className="h-4 w-4 text-indigo-600" />
                      3. Mẫu đánh giá năng lực theo Đợt thực tập (tùy chọn nạp sẵn tiêu chí)
                    </label>
                    {selectedBatchId && (
                      <span className="text-[11px] font-medium text-indigo-700">
                        {loadingBatchTemplates
                          ? "Đang tải mẫu của đợt..."
                          : `${batchSpecificTemplates.length} mẫu riêng của đợt • ${globalFallbackTemplates.length} mẫu chuẩn chung`}
                      </span>
                    )}
                  </div>

                  {!selectedBatchId ? (
                    <p className="text-xs text-slate-500">
                      Vui lòng chọn <strong>Đợt thực tập IOC</strong> trước để hiển thị các mẫu khung đánh giá thuộc đợt đó.
                    </p>
                  ) : (
                    <>
                      <div className="flex flex-col sm:flex-row gap-2">
                        <select
                          disabled={loadingBatchTemplates}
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
                            if (selectedSkills.length === 0) {
                              applyEvaluationTemplate(tpl, "replace");
                            }
                          }}
                          className="flex-1 h-10 px-3 text-sm rounded-lg border border-border bg-white text-foreground outline-none focus:border-primary"
                        >
                          <option value="">-- Không chọn mẫu (tự chọn kỹ năng ở Bước 2) --</option>
                          {batchSpecificTemplates.length > 0 && (
                            <optgroup label={`Mẫu riêng của đợt ${selectedBatchId}`}>
                              {batchSpecificTemplates.map((tpl) => (
                                <option key={tpl.id} value={tpl.id}>
                                  [Đợt {selectedBatchId}] {tpl.name} ({tpl.criteria?.length ?? 0} tiêu chí)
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

                        {selectedTemplateObj && (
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
                        <div className="flex flex-wrap gap-1.5 pt-1">
                          {(selectedTemplateObj.criteria ?? []).map((c) => (
                            <span
                              key={c.id}
                              className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-indigo-50 border border-indigo-200 text-[11px] text-indigo-900 font-medium"
                            >
                              {c.skillName || c.skillCode}
                              <span className="text-indigo-500">≥{c.minScore ?? 0}đ</span>
                            </span>
                          ))}
                        </div>
                      )}
                    </>
                  )}
                </div>

                {/* Multi-select Ứng viên (tự động lọc bỏ ứng viên đã tham gia thực tập) */}
                <div
                  id="staff-jd-candidates"
                  className={cn(
                    "space-y-2 rounded-xl transition-all",
                    customErrors.candidates && "p-2.5 -m-2.5 border border-danger bg-rose-50/40 ring-2 ring-danger/15"
                  )}
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <label
                      htmlFor="staff-jd-candidates-search"
                      className="flex items-center gap-1.5 text-sm font-medium text-foreground"
                    >
                      <Users className="h-4 w-4 text-indigo-600" />
                      Ứng viên tham gia JD &amp; Đợt thực tập ({enrolledCandidates.length}){" "}
                      <span className="text-danger">*</span>
                    </label>
                    <div className="flex items-center gap-2">
                      {hiddenIneligibleCount > 0 && (
                        <span className="text-[11px] font-medium text-indigo-700 bg-white border border-indigo-200 rounded-full px-2.5 py-0.5">
                          Đã tự động lọc bỏ {hiddenIneligibleCount} ứng viên đã tham gia thực tập
                        </span>
                      )}
                      {loadingCandidates && <Loader2 className="h-3.5 w-3.5 animate-spin text-slate-400" />}
                    </div>
                  </div>

                  {enrolledCandidates.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      {enrolledCandidates.map((c) => (
                        <span
                          key={c.userId}
                          className="inline-flex items-center gap-1 rounded-full bg-indigo-100 border border-indigo-200 px-2.5 py-1 text-xs font-semibold text-indigo-900"
                        >
                          {c.fullName || c.email}
                          <button
                            type="button"
                            onClick={() =>
                              updateEnrolledCandidates((prev) => prev.filter((x) => x.userId !== c.userId))
                            }
                            className="hover:text-rose-600 cursor-pointer"
                          >
                            <X className="h-3 w-3" />
                          </button>
                        </span>
                      ))}
                    </div>
                  )}

                  <div className="relative">
                    <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      id="staff-jd-candidates-search"
                      type="text"
                      value={candidateSearch}
                      onChange={(e) => setCandidateSearch(e.target.value)}
                      placeholder="Tìm ứng viên chưa tham gia thực tập theo tên hoặc email..."
                      className="w-full h-9 pl-9 pr-3 text-sm rounded-lg border border-slate-200 bg-white outline-none focus:border-primary"
                    />
                  </div>

                  <div className="max-h-44 overflow-y-auto divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white">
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
                        return (
                          <label
                            key={cand.userId}
                            className="flex items-center justify-between px-3 py-2 text-xs gap-2 hover:bg-slate-50 cursor-pointer"
                          >
                            <div className="flex items-center gap-2 min-w-0">
                              <input
                                type="checkbox"
                                checked={checked}
                                onChange={() =>
                                  updateEnrolledCandidates((prev) =>
                                    checked
                                      ? prev.filter((x) => x.userId !== cand.userId)
                                      : [...prev, cand]
                                  )
                                }
                                className="rounded border-slate-300 text-indigo-600"
                              />
                              <div className="flex items-center gap-2 truncate">
                                <span className="font-semibold text-slate-800 truncate">
                                  {cand.fullName || cand.email}
                                </span>
                                {cand.email && <span className="text-slate-500 truncate">{cand.email}</span>}
                              </div>
                            </div>
                            {cand.classCode && (
                              <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-600 shrink-0">
                                {cand.classCode}
                              </span>
                            )}
                          </label>
                        );
                      })
                    )}
                  </div>
                  {customErrors.candidates && (
                    <p className="text-xs text-danger font-medium">{customErrors.candidates}</p>
                  )}
                </div>
              </div>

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
                    readOnly
                    min={1}
                    className="bg-indigo-50/60 font-semibold text-indigo-900"
                    error={errors.quantity?.message}
                    {...register("quantity", { valueAsNumber: true })}
                  />
                  <p className="text-[11px] text-indigo-700">
                    Tự động đồng bộ theo số ứng viên đã tích ({enrolledCandidates.length} người)
                  </p>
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

                <div className="space-y-1.5">
                  <label className="block text-sm font-medium text-foreground">
                    Lời nhắn trao đổi gửi tới HR (hiển thị ngay trong khung chat Zalo)
                  </label>
                  <textarea
                    rows={2}
                    placeholder="VD: Gửi chị HR xem giúp nhóm 4 thực tập sinh Java đợt này, chị bổ sung mức trợ cấp và xác nhận giúp em nhé..."
                    className="w-full rounded-lg border border-sky-200 bg-sky-50/40 p-3 text-sm text-foreground outline-none focus:border-sky-500"
                    {...register("message")}
                  />
                </div>
              </div>

              <div className="flex justify-end pt-4">
                <Button variant="primary" onClick={handleNextStep}>
                  Tiếp tục: Kỹ năng yêu cầu
                </Button>
              </div>
            </CardContent>
          </Card>
        </div>

        {activeStep === 2 && (
          <div className="space-y-6">
            <div className="rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-3 text-xs text-indigo-900 space-y-1">
              <p>
                <strong>Bước cuối — Chọn kỹ năng yêu cầu:</strong> Chọn ít nhất 1 kỹ năng bắt buộc cho JD Nội bộ.
                Khi HR xác nhận tiếp nhận, hệ thống sẽ tự động kích hoạt JD và ghi danh toàn bộ ứng viên vào đợt IOC.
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
                variant="primary"
                onClick={handleSubmitProposal}
                isLoading={isSubmitting}
                leftIcon={<Send className="h-4 w-4" />}
              >
                Gửi đề xuất JD Nội bộ tới HR
              </Button>
            </div>
          </div>
        )}
      </form>
    </div>
  );
}

export default StaffProposePrivateJdPage;
