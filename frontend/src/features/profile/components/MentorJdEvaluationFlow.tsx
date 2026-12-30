import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  UserCircle,
  Briefcase,
  CheckCircle2,
  Lock,
  Loader2,
  Save,
  Send,
  Search,
  Layers,
  AlertTriangle,
  Sparkles,
  Award,
  Building2,
  ClipboardCheck,
  ExternalLink,
} from "lucide-react";
import { toast } from "sonner";
import { confirmAction } from "@/store/useConfirmStore";
import {
  evaluationApi,
  type EvaluationDetailResponse,
  type JdSkillScoreRequest,
} from "../../../api/endpoints/evaluation.api";
import { candidateKeys } from "../../../api/queryKeys";
import { Card, CardContent, CardHeader, CardTitle } from "../../../components/common/Card";
import { Button } from "../../../components/common/Button";
import { Modal } from "../../../components/common/Modal";
import { cn } from "../../../utils/cn";
import {
  FIVE_SCALE_LABELS,
  FIVE_SCALE_LEVELS,
  fiveScaleToScore,
  scoreToFiveLevel,
  scoreToFiveScale,
} from "../utils/evaluationUtils";
import { shouldToastInCatch } from "@/utils/jobSafety";

interface Props {
  initialUserId?: string;
  initialJobId?: string;
  initialBatchId?: string;
  existingEvaluation?: EvaluationDetailResponse | null;
  onDirtyChange?: (dirty: boolean) => void;
}

const PERIOD_PRESETS = [
  "Đánh giá giữa kỳ",
  "Đánh giá cuối kỳ",
  "Đánh giá định kỳ",
  "Đánh giá bổ sung",
];

function formatTimeHHMM(date: Date): string {
  const hh = String(date.getHours()).padStart(2, "0");
  const mm = String(date.getMinutes()).padStart(2, "0");
  return `${hh}:${mm}`;
}

export function MentorJdEvaluationFlow({
  initialUserId = "",
  initialJobId = "",
  initialBatchId = "",
  existingEvaluation = null,
  onDirtyChange,
}: Props) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const isExistingSubmitted = existingEvaluation?.status === "SUBMITTED";
  const [jdSearch, setJdSearch] = useState("");
  const [candidateSearch, setCandidateSearch] = useState("");
  const [selectedBatchFilter, setSelectedBatchFilter] = useState<string>(
    existingEvaluation?.batchId || initialBatchId
  );
  const [selectedUserId, setSelectedUserId] = useState<string>(
    existingEvaluation?.userId || initialUserId
  );
  const [selectedJobId, setSelectedJobId] = useState<string>(
    existingEvaluation?.jobId || initialJobId
  );
  const [selectedBatchId, setSelectedBatchId] = useState<string>(
    existingEvaluation?.batchId || initialBatchId
  );
  const [activeEvalId, setActiveEvalId] = useState<string | null>(
    existingEvaluation?.id || null
  );
  const [allowNewPeriod, setAllowNewPeriod] = useState<boolean>(false);

  const [periodLabel, setPeriodLabel] = useState<string>(
    existingEvaluation?.periodLabel || "Đánh giá định kỳ"
  );
  const [skillScores, setSkillScores] = useState<Record<string, number>>({});
  const [skillComments, setSkillComments] = useState<Record<string, string>>({});
  const [overallComment, setOverallComment] = useState<string>(
    existingEvaluation?.overallComment || ""
  );
  const [isDirty, setIsDirty] = useState(false);
  const [lastSavedText, setLastSavedText] = useState<string | null>(null);
  const [isSubmitConfirmOpen, setIsSubmitConfirmOpen] = useState(false);
  const [hydratedKey, setHydratedKey] = useState<string>("");

  // STEP 1: Assigned IOC batches & JDs of current mentor
  const { data: assignedJdsData, isLoading: jdsLoading } = useQuery({
    queryKey: ["mentor-assigned-jds", selectedBatchFilter || "ALL"],
    queryFn: () => evaluationApi.getAssignedJds(selectedBatchFilter || undefined),
    enabled: !isExistingSubmitted,
  });

  const assignedBatches = assignedJdsData?.batches ?? [];
  const filteredJds = useMemo(() => {
    const jds = assignedJdsData?.jds ?? [];
    const q = jdSearch.trim().toLowerCase();
    if (!q) return jds;
    return jds.filter(
      (j) =>
        j.jobTitle.toLowerCase().includes(q) ||
        (j.position && j.position.toLowerCase().includes(q)) ||
        j.companyName.toLowerCase().includes(q) ||
        (j.iocBatchName && j.iocBatchName.toLowerCase().includes(q)) ||
        (j.iocBatchId && j.iocBatchId.toLowerCase().includes(q))
    );
  }, [assignedJdsData?.jds, jdSearch]);

  // STEP 2: Candidates enrolled / participating in the chosen JD (unlocked ONLY when selectedJobId is set)
  const { data: jdCandidates = [], isLoading: candidatesLoading } = useQuery({
    queryKey: ["mentor-jd-candidates", selectedJobId, selectedBatchFilter || selectedBatchId || ""],
    queryFn: () =>
      evaluationApi.getAssignedCandidatesForJd(
        selectedJobId,
        (selectedBatchFilter || selectedBatchId || undefined) as string | undefined
      ),
    enabled: Boolean(selectedJobId) && !isExistingSubmitted,
  });

  const filteredCandidates = useMemo(() => {
    const q = candidateSearch.trim().toLowerCase();
    if (!q) return jdCandidates;
    return jdCandidates.filter(
      (c) =>
        c.fullName.toLowerCase().includes(q) ||
        (c.email && c.email.toLowerCase().includes(q)) ||
        (c.classCode && c.classCode.toLowerCase().includes(q))
    );
  }, [jdCandidates, candidateSearch]);

  // STEP 3: JD Skills & IOC context (unlocked ONLY when selectedJobId AND selectedUserId are set)
  const {
    data: evalContext,
    isLoading: contextLoading,
    isError: contextError,
    refetch: refetchContext,
  } = useQuery({
    queryKey: ["mentor-jd-eval-context", selectedJobId, selectedUserId, selectedBatchId],
    queryFn: () => evaluationApi.getJdEvaluationContext(selectedJobId, selectedUserId, selectedBatchId || undefined),
    enabled: Boolean(selectedUserId && selectedJobId),
    retry: false,
  });

  // Hydrate draft / existing evaluation once per target pair during render
  const hydrateSource = existingEvaluation || (!allowNewPeriod ? evalContext?.existingDraft : null);
  const nextHydrationKey =
    selectedUserId && selectedJobId && (existingEvaluation || evalContext)
      ? `${selectedUserId}|${selectedJobId}|${hydrateSource?.id || "new"}|${allowNewPeriod}`
      : "";
  if (nextHydrationKey && hydratedKey !== nextHydrationKey) {
    setHydratedKey(nextHydrationKey);
    if (hydrateSource) {
      setActiveEvalId(hydrateSource.id);
      setPeriodLabel(hydrateSource.periodLabel || "Đánh giá định kỳ");
      setOverallComment(hydrateSource.overallComment || "");
      const nextScores: Record<string, number> = {};
      const nextComments: Record<string, string> = {};
      for (const s of hydrateSource.jdSkillScores || []) {
        nextScores[s.jobSkillRef] = s.score;
        if (s.comment) nextComments[s.jobSkillRef] = s.comment;
      }
      setSkillScores(nextScores);
      setSkillComments(nextComments);
      setIsDirty(false);
    } else {
      setActiveEvalId(null);
      setSkillScores({});
      setSkillComments({});
      setOverallComment("");
      setIsDirty(false);
    }
  }

  // Warn before browser refresh / tab close or SPA link click when dirty
  useEffect(() => {
    onDirtyChange?.(isDirty && !isExistingSubmitted);
    return () => onDirtyChange?.(false);
  }, [isDirty, isExistingSubmitted, onDirtyChange]);

  useEffect(() => {
    const handler = (e: BeforeUnloadEvent) => {
      if (isDirty && !isExistingSubmitted) {
        e.preventDefault();
        e.returnValue = "";
      }
    };
    const onLinkClick = (e: MouseEvent) => {
      if (!isDirty || isExistingSubmitted) return;
      const anchor = (e.target as Element | null)?.closest("a[href]");
      if (!anchor) return;
      if (anchor.getAttribute("target") === "_blank") return;
      const href = anchor.getAttribute("href") || "";
      if (!href || href.startsWith("#")) return;
      e.preventDefault();
      e.stopPropagation();
      void confirmAction({
        title: "Rời khỏi trang đánh giá",
        message: "Bạn đang có điểm đánh giá chưa lưu. Bạn có chắc muốn rời khỏi trang này?",
        confirmLabel: "Rời trang",
        variant: "danger",
      }).then((ok) => {
        if (ok) {
          setIsDirty(false);
          if (href.startsWith("/")) {
            navigate(href);
          } else {
            window.location.href = href;
          }
        }
      });
    };
    window.addEventListener("beforeunload", handler);
    document.addEventListener("click", onLinkClick, true);
    return () => {
      window.removeEventListener("beforeunload", handler);
      document.removeEventListener("click", onLinkClick, true);
    };
  }, [isDirty, isExistingSubmitted, navigate]);

  const displayedSkills = useMemo(() => {
    if (isExistingSubmitted && existingEvaluation?.jdSkillScores?.length) {
      return existingEvaluation.jdSkillScores.map((s) => ({
        jobSkillRef: s.jobSkillRef,
        catalogSkillId: s.skillId ?? null,
        skillCode: s.skillCode ?? s.jobSkillRef,
        skillName: s.skillName,
        required: s.required,
        minScore: s.minScore,
        mappedToCatalog: Boolean(s.skillId),
        candidateCurrentScore: null as number | null,
        candidateCurrentLevel: null as string | null,
      }));
    }
    return evalContext?.jdSkills ?? [];
  }, [isExistingSubmitted, existingEvaluation, evalContext]);

  const buildPayloadScores = useCallback((): JdSkillScoreRequest[] => {
    const list: JdSkillScoreRequest[] = [];
    for (const sk of displayedSkills) {
      const val = skillScores[sk.jobSkillRef];
      if (val !== undefined && !Number.isNaN(val)) {
        list.push({
          jobSkillRef: sk.jobSkillRef,
          skillId: sk.catalogSkillId ?? null,
          skillCode: sk.skillCode ?? sk.jobSkillRef,
          skillName: sk.skillName,
          required: sk.required,
          minScore: sk.minScore,
          weight: sk.required ? 2 : 1,
          score: Math.min(100, Math.max(0, Math.round(val))),
          comment: skillComments[sk.jobSkillRef]?.trim() || undefined,
        });
      }
    }
    return list;
  }, [displayedSkills, skillScores, skillComments]);

  const saveDraftMutation = useMutation({
    mutationFn: async (silent: boolean) => {
      const jdSkillScoresPayload = buildPayloadScores();
      if (!selectedUserId || !selectedJobId) return null;
      const batchIdToUse = selectedBatchId || evalContext?.job.iocBatchId || evalContext?.iocSummary?.batchId || undefined;
      if (activeEvalId) {
        const updated = await evaluationApi.updateEvaluation(activeEvalId, {
          overallComment,
          periodLabel: periodLabel.trim() || undefined,
          jdSkillScores: jdSkillScoresPayload,
        });
        return { data: updated, silent };
      }
      const created = await evaluationApi.createEvaluation({
        evaluationMode: "JD_SKILL",
        userId: selectedUserId,
        jobId: selectedJobId,
        context: "INTERNSHIP",
        batchId: batchIdToUse,
        periodLabel: periodLabel.trim() || undefined,
        overallComment,
        allowDuplicate: allowNewPeriod,
        jdSkillScores: jdSkillScoresPayload,
      });
      return { data: created, silent };
    },
    onSuccess: (result) => {
      if (!result?.data) return;
      setActiveEvalId(result.data.id);
      setIsDirty(false);
      setLastSavedText(`Đã lưu nháp lúc ${formatTimeHHMM(new Date())}`);
      if (!result.silent) {
        toast.success("Đã lưu bản nháp đánh giá kỹ năng JD");
      }
      queryClient.invalidateQueries({ queryKey: ["mentor-candidate-jds", selectedUserId] });
    },
    onError: (err: unknown, silent: boolean) => {
      if (!silent) {
        const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
        if (shouldToastInCatch(err)) {
          toast.error(msg || "Không thể lưu bản nháp đánh giá");
        }
      }
    },
  });

  // Auto-save every 30s when dirty
  useEffect(() => {
    if (!isDirty || isExistingSubmitted || !selectedUserId || !selectedJobId) return;
    const timer = window.setInterval(() => {
      if (!saveDraftMutation.isPending && Object.keys(skillScores).length > 0) {
        saveDraftMutation.mutate(true);
      }
    }, 30000);
    return () => window.clearInterval(timer);
  }, [isDirty, isExistingSubmitted, selectedUserId, selectedJobId, skillScores, saveDraftMutation]);

  const submitMutation = useMutation({
    mutationFn: async () => {
      const jdSkillScoresPayload = buildPayloadScores();
      const batchIdToUse = selectedBatchId || evalContext?.job.iocBatchId || evalContext?.iocSummary?.batchId || undefined;
      let evalId = activeEvalId;
      if (evalId) {
        await evaluationApi.updateEvaluation(evalId, {
          overallComment,
          periodLabel: periodLabel.trim() || undefined,
          jdSkillScores: jdSkillScoresPayload,
        });
      } else {
        const created = await evaluationApi.createEvaluation({
          evaluationMode: "JD_SKILL",
          userId: selectedUserId,
          jobId: selectedJobId,
          context: "INTERNSHIP",
          batchId: batchIdToUse,
          periodLabel: periodLabel.trim() || undefined,
          overallComment,
          allowDuplicate: allowNewPeriod,
          jdSkillScores: jdSkillScoresPayload,
        });
        evalId = created.id;
        setActiveEvalId(evalId);
      }
      return await evaluationApi.submitEvaluation(evalId);
    },
    onSuccess: (submitted) => {
      setIsSubmitConfirmOpen(false);
      setIsDirty(false);
      toast.success("Đã gửi phiếu đánh giá kỹ năng JD và cập nhật năng lực xác thực cho ứng viên!");
      queryClient.invalidateQueries({ queryKey: ["mentor-assigned-jds"] });
      queryClient.invalidateQueries({ queryKey: ["mentor-jd-candidates", selectedJobId] });
      queryClient.invalidateQueries({ queryKey: ["mentor-assigned-candidates"] });
      queryClient.invalidateQueries({ queryKey: ["mentor-candidate-jds", selectedUserId] });
      queryClient.invalidateQueries({ queryKey: ["mentor-jd-eval-context"] });
      queryClient.invalidateQueries({ queryKey: ["mentor-students"] });
      queryClient.invalidateQueries({ queryKey: ["mentor-evaluation-tasks"] });
      if (selectedUserId) {
        queryClient.invalidateQueries({ queryKey: candidateKeys.skills.byUser(selectedUserId) });
      }
      navigate(`/mentor/evaluations/${submitted.id}`, { replace: true });
    },
    onError: (err: unknown) => {
      setIsSubmitConfirmOpen(false);
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      if (shouldToastInCatch(err)) {
        toast.error(msg || "Không thể gửi phiếu đánh giá, vui lòng kiểm tra lại điểm từng kỹ năng");
      }
    },
  });

  const handleSelectBatchFilter = async (batchId: string) => {
    if (batchId === selectedBatchFilter) return;
    if (selectedJobId && isDirty) {
      const ok = await confirmAction({
        title: "Đổi đợt thực tập",
        message: "Bạn đang có thay đổi chưa lưu. Đổi đợt thực tập sẽ đặt lại lựa chọn JD và ứng viên?",
        confirmLabel: "Tiếp tục",
        variant: "danger",
      });
      if (!ok) return;
    }
    setSelectedBatchFilter(batchId);
    if (selectedJobId && batchId) {
      const currentJd = (assignedJdsData?.jds ?? []).find((j) => j.jobId === selectedJobId);
      if (currentJd && currentJd.iocBatchId && currentJd.iocBatchId !== batchId) {
        setSelectedJobId("");
        setSelectedBatchId(batchId);
        setSelectedUserId("");
        setActiveEvalId(null);
        setAllowNewPeriod(false);
        setSkillScores({});
        setSkillComments({});
        setOverallComment("");
        setIsDirty(false);
        setLastSavedText(null);
        setHydratedKey("");
      }
    }
  };

  const handleSelectJob = async (jobId: string, batchId?: string | null) => {
    if (jobId === selectedJobId) return;
    if (isDirty) {
      const ok = await confirmAction({
        title: "Chuyển sang JD khác",
        message: "Bạn đang có thay đổi chưa lưu cho JD hiện tại. Bạn có chắc muốn chuyển sang JD khác?",
        confirmLabel: "Chuyển JD",
        variant: "danger",
      });
      if (!ok) return;
    }
    setSelectedJobId(jobId);
    setSelectedBatchId(batchId || selectedBatchFilter || "");
    setSelectedUserId("");
    setActiveEvalId(null);
    setAllowNewPeriod(false);
    setSkillScores({});
    setSkillComments({});
    setOverallComment("");
    setIsDirty(false);
    setLastSavedText(null);
    setHydratedKey("");
  };

  const handleSelectCandidate = async (uid: string) => {
    if (uid === selectedUserId) return;
    if (isDirty) {
      const ok = await confirmAction({
        title: "Chuyển ứng viên",
        message: "Bạn đang có thay đổi chưa lưu. Chuyển ứng viên sẽ xóa các điểm chưa lưu hiện tại?",
        confirmLabel: "Chuyển ứng viên",
        variant: "danger",
      });
      if (!ok) return;
    }
    setSelectedUserId(uid);
    setActiveEvalId(null);
    setAllowNewPeriod(false);
    setSkillScores({});
    setSkillComments({});
    setOverallComment("");
    setIsDirty(false);
    setLastSavedText(null);
    setHydratedKey("");
  };

  const missingSkillNames = useMemo(() => {
    return displayedSkills
      .filter((sk) => skillScores[sk.jobSkillRef] === undefined || Number.isNaN(skillScores[sk.jobSkillRef]))
      .map((sk) => sk.skillName);
  }, [displayedSkills, skillScores]);

  const liveWeightedAvg = useMemo(() => {
    let wSum = 0;
    let wTotal = 0;
    for (const sk of displayedSkills) {
      const s = skillScores[sk.jobSkillRef];
      if (s !== undefined && !Number.isNaN(s)) {
        const w = sk.required ? 2 : 1;
        wSum += s * w;
        wTotal += w;
      }
    }
    return wTotal > 0 ? Math.round((wSum / wTotal) * 100) / 100 : null;
  }, [displayedSkills, skillScores]);

  const step1Done = Boolean(selectedJobId);
  const step2Done = Boolean(selectedJobId && selectedUserId);

  return (
    <div className="space-y-6">
      {/* 3-Step Sticky Stepper */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        {[
          {
            step: 1,
            title: "Bước 1: Chọn đợt & JD (Bắt buộc)",
            subtitle: step1Done
              ? evalContext?.job.title ||
                (assignedJdsData?.jds ?? []).find((j) => j.jobId === selectedJobId)?.jobTitle ||
                "Đã chọn JD"
              : selectedBatchFilter
                ? `Đã lọc đợt ${selectedBatchFilter} — vui lòng chọn JD`
                : "Chọn đợt thực tập IOC và JD bạn phụ trách",
            active: !step1Done,
            done: step1Done,
          },
          {
            step: 2,
            title: "Bước 2: Chọn ứng viên trong JD",
            subtitle: step2Done
              ? evalContext?.candidate.fullName ||
                jdCandidates.find((c) => c.userId === selectedUserId)?.fullName ||
                "Đã chọn ứng viên"
              : step1Done
                ? "Chọn ứng viên đang tham gia JD đã chọn"
                : "Hoàn thành Bước 1 để mở khóa",
            active: step1Done && !step2Done,
            done: step2Done,
          },
          {
            step: 3,
            title: "Bước 3: Chấm kỹ năng của JD",
            subtitle: step2Done
              ? `${displayedSkills.length} kỹ năng yêu cầu của JD`
              : "Hoàn thành Bước 2 để hiển thị kỹ năng JD",
            active: step2Done,
            done: isExistingSubmitted,
          },
        ].map((item) => (
          <div
            key={item.step}
            className={cn(
              "rounded-xl border p-3.5 transition-all flex items-start gap-3",
              item.done
                ? "bg-emerald-50/70 border-emerald-200"
                : item.active
                  ? "bg-red-50/60 border-primary/40 shadow-xs"
                  : "bg-background/60 border-border opacity-75"
            )}
          >
            <div
              className={cn(
                "w-7 h-7 rounded-full flex items-center justify-center text-xs font-bold shrink-0",
                item.done
                  ? "bg-emerald-600 text-white"
                  : item.active
                    ? "bg-primary text-white"
                    : "bg-slate-200 text-muted"
              )}
            >
              {item.done ? <CheckCircle2 className="w-4 h-4" /> : item.step}
            </div>
            <div className="min-w-0">
              <p className="text-xs font-bold text-foreground">{item.title}</p>
              <p className="text-xs text-muted truncate mt-0.5">{item.subtitle}</p>
            </div>
          </div>
        ))}
      </div>

      {/* BƯỚC 1: CHỌN ĐỢT THỰC TẬP IOC & CHỌN JD */}
      {!isExistingSubmitted && (
        <Card>
          <CardHeader className="pb-3">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <CardTitle className="text-base flex items-center gap-2">
                <Briefcase className="w-5 h-5 text-primary" />
                Bước 1: Chọn đợt thực tập IOC &amp; JD đánh giá <span className="text-danger">*</span>
              </CardTitle>
              <div className="relative w-full sm:w-64">
                <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={jdSearch}
                  onChange={(e) => setJdSearch(e.target.value)}
                  placeholder="Tìm theo tên JD, công ty, đợt..."
                  className="w-full h-9 pl-9 pr-3 text-xs rounded-lg border border-border bg-surface outline-none focus:border-primary"
                />
              </div>
            </div>

            {/* Batch selector pills */}
            {assignedBatches.length > 0 && (
              <div className="flex flex-wrap items-center gap-1.5 pt-2">
                <span className="text-xs font-semibold text-muted mr-1 flex items-center gap-1">
                  <Layers className="w-3.5 h-3.5" /> Đợt IOC:
                </span>
                <button
                  type="button"
                  onClick={() => handleSelectBatchFilter("")}
                  className={cn(
                    "px-3 py-1 rounded-full text-xs font-semibold border transition-all cursor-pointer",
                    !selectedBatchFilter
                      ? "bg-primary text-white border-primary"
                      : "bg-surface text-muted border-border hover:bg-background/60"
                  )}
                >
                  Tất cả đợt ({assignedBatches.reduce((sum, b) => sum + b.jdCount, 0) || (assignedJdsData?.jds ?? []).length})
                </button>
                {assignedBatches.map((batch) => (
                  <button
                    key={batch.batchId}
                    type="button"
                    onClick={() => handleSelectBatchFilter(batch.batchId)}
                    className={cn(
                      "px-3 py-1 rounded-full text-xs font-semibold border transition-all cursor-pointer",
                      selectedBatchFilter === batch.batchId
                        ? "bg-primary text-white border-primary"
                        : "bg-surface text-muted border-border hover:bg-background/60"
                    )}
                  >
                    {batch.batchName || batch.batchId} ({batch.jdCount} JD • {batch.candidateCount} HV)
                  </button>
                ))}
              </div>
            )}
          </CardHeader>
          <CardContent>
            {jdsLoading ? (
              <div className="py-6 text-center text-sm text-muted flex items-center justify-center gap-2">
                <Loader2 className="w-4 h-4 animate-spin" /> Đang tải danh sách đợt thực tập và JD được phân công...
              </div>
            ) : filteredJds.length === 0 ? (
              <div className="rounded-xl border border-dashed border-border bg-background/60 p-6 text-center space-y-2">
                <p className="text-sm font-semibold text-foreground/90">
                  {selectedBatchFilter
                    ? `Chưa có JD nào trong đợt ${selectedBatchFilter} được phân công cho bạn`
                    : "Chưa có JD nào được phân công cho bạn"}
                </p>
                <p className="text-xs text-muted">
                  Bạn có thể đề xuất mở đợt thực tập nội bộ (Private JD) tới HR để gắn danh sách ứng viên tham gia.
                </p>
                <Button
                  size="sm"
                  variant="primary"
                  onClick={() => navigate("/mentor/internal-proposals")}
                >
                  Đề xuất JD nội bộ tới HR
                </Button>
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3 max-h-72 overflow-y-auto pr-1">
                {filteredJds.map((jd) => {
                  const selected = jd.jobId === selectedJobId;
                  const isPrivate = jd.visibility === "PRIVATE";
                  return (
                    <button
                      key={jd.jobId}
                      type="button"
                      onClick={() => handleSelectJob(jd.jobId, jd.iocBatchId)}
                      className={cn(
                        "text-left rounded-xl border p-4 transition-all cursor-pointer space-y-2",
                        selected
                          ? "border-primary bg-red-50/50 ring-2 ring-primary/20"
                          : "border-border bg-surface hover:border-primary/40 hover:bg-background/60"
                      )}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-1.5 mb-1">
                            <span
                              className={cn(
                                "px-2 py-0.5 rounded-full text-[11px] font-semibold border",
                                isPrivate
                                  ? "bg-indigo-50 text-indigo-700 border-indigo-200"
                                  : "bg-slate-100 text-foreground/90 border-border"
                              )}
                            >
                              {isPrivate ? "JD Nội bộ (Private)" : "JD Công khai"}
                            </span>
                            {jd.iocBatchId && (
                              <span className="px-2 py-0.5 rounded-full text-[11px] font-medium bg-emerald-50 text-emerald-700 border border-emerald-200">
                                {jd.iocBatchName || jd.iocBatchId}
                              </span>
                            )}
                          </div>
                          <p className="text-sm font-bold text-foreground">{jd.jobTitle}</p>
                          <p className="text-xs text-muted flex items-center gap-1 mt-0.5">
                            <Building2 className="w-3.5 h-3.5" /> {jd.companyName}
                          </p>
                        </div>
                        {selected && <CheckCircle2 className="w-5 h-5 text-primary shrink-0" />}
                      </div>

                      <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-slate-100 text-xs text-muted">
                        <span className="font-medium">
                          {jd.candidateCount} ứng viên • {jd.jdSkillCount} kỹ năng JD
                        </span>
                        <span
                          className={cn(
                            "px-2 py-0.5 rounded-md font-semibold text-[11px]",
                            jd.pendingEvalCount === 0 && jd.candidateCount > 0
                              ? "bg-emerald-100 text-emerald-800"
                              : "bg-amber-100 text-amber-800"
                          )}
                        >
                          {jd.submittedEvalCount}/{jd.candidateCount} đã gửi
                        </span>
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </CardContent>
        </Card>
      )}

      {/* BƯỚC 2: CHỌN ỨNG VIÊN TRONG JD ĐÃ CHỌN */}
      {!isExistingSubmitted && (
        <Card className={cn(!step1Done && "opacity-60")}>
          <CardHeader className="pb-3">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <CardTitle className="text-base flex items-center gap-2">
                {step1Done ? (
                  <UserCircle className="w-5 h-5 text-primary" />
                ) : (
                  <Lock className="w-5 h-5 text-slate-400" />
                )}
                Bước 2: Chọn ứng viên tham gia JD đã chọn <span className="text-danger">*</span>
              </CardTitle>
              {step1Done && (
                <div className="relative w-full sm:w-64">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    value={candidateSearch}
                    onChange={(e) => setCandidateSearch(e.target.value)}
                    placeholder="Tìm ứng viên theo tên, email..."
                    className="w-full h-9 pl-9 pr-3 text-xs rounded-lg border border-border bg-surface outline-none focus:border-primary"
                  />
                </div>
              )}
            </div>
          </CardHeader>
          <CardContent>
            {!step1Done ? (
              <div className="rounded-xl border border-dashed border-border bg-background/60 p-6 text-center text-sm text-muted">
                Vui lòng chọn <strong>Đợt thực tập &amp; JD ở Bước 1</strong> trước để xem danh sách ứng viên đang tham gia JD đó.
              </div>
            ) : candidatesLoading ? (
              <div className="py-6 text-center text-sm text-muted flex items-center justify-center gap-2">
                <Loader2 className="w-4 h-4 animate-spin" /> Đang tải danh sách ứng viên trong JD...
              </div>
            ) : filteredCandidates.length === 0 ? (
              <div className="rounded-xl border border-dashed border-amber-300 bg-amber-50/50 p-6 text-center space-y-2.5">
                <AlertTriangle className="w-6 h-6 text-amber-600 mx-auto" />
                <p className="text-sm font-semibold text-foreground">
                  Chưa có ứng viên nào trong JD này thuộc phạm vi bạn phụ trách
                </p>
                <p className="text-xs text-muted max-w-md mx-auto">
                  Hãy kiểm tra bộ lọc Đợt IOC hoặc đề xuất bổ sung ứng viên vào JD nội bộ với HR.
                </p>
                <Button
                  size="sm"
                  variant="primary"
                  leftIcon={<ExternalLink className="w-3.5 h-3.5" />}
                  onClick={() => navigate("/mentor/internal-proposals")}
                >
                  Quản lý đề xuất JD nội bộ
                </Button>
              </div>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 max-h-64 overflow-y-auto pr-1">
                {filteredCandidates.map((cand) => {
                  const selected = cand.userId === selectedUserId;
                  return (
                    <button
                      key={cand.userId}
                      type="button"
                      onClick={() => handleSelectCandidate(cand.userId)}
                      className={cn(
                        "text-left rounded-xl border p-3.5 transition-all cursor-pointer",
                        selected
                          ? "border-primary bg-red-50/50 ring-2 ring-primary/20"
                          : "border-border bg-surface hover:border-primary/40 hover:bg-background/60"
                      )}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <p className="text-sm font-bold text-foreground truncate">{cand.fullName}</p>
                          <p className="text-xs text-muted truncate">{cand.email || cand.userId.slice(0, 8)}</p>
                        </div>
                        {selected && <CheckCircle2 className="w-4 h-4 text-primary shrink-0" />}
                      </div>
                      <div className="flex flex-wrap items-center justify-between gap-1.5 mt-2.5 text-[11px]">
                        <span className="px-2 py-0.5 rounded-md bg-slate-100 text-foreground/90 font-medium">
                          {cand.acceptedTasksCount} task IOC
                        </span>
                        <span
                          className={cn(
                            "px-2 py-0.5 rounded-md font-semibold",
                            cand.latestEvaluationStatus === "SUBMITTED"
                              ? "bg-emerald-100 text-emerald-800"
                              : cand.latestEvaluationStatus === "DRAFT"
                                ? "bg-amber-100 text-amber-800"
                                : "bg-slate-100 text-muted"
                          )}
                        >
                          {cand.latestEvaluationStatus === "SUBMITTED"
                            ? `Đã gửi (${cand.submittedCount})`
                            : cand.latestEvaluationStatus === "DRAFT"
                              ? "Có bản nháp"
                              : "Chưa đánh giá"}
                        </span>
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </CardContent>
        </Card>
      )}

      {/* BƯỚC 3: HIỂN THỊ KỸ NĂNG CỦA JD & CHẤM ĐIỂM THAM CHIẾU IOC */}
      <Card className={cn(!step2Done && "opacity-60")}>
        <CardHeader className="pb-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <CardTitle className="text-base flex items-center gap-2">
              {step2Done ? (
                <ClipboardCheck className="w-5 h-5 text-primary" />
              ) : (
                <Lock className="w-5 h-5 text-slate-400" />
              )}
              Bước 3: Đánh giá kỹ năng yêu cầu của JD
            </CardTitle>
            <div className="flex items-center gap-2 text-xs">
              {lastSavedText && <span className="text-emerald-700 font-medium">{lastSavedText}</span>}
              {isExistingSubmitted && (
                <span className="px-2.5 py-1 rounded-full bg-emerald-100 text-emerald-800 font-semibold inline-flex items-center gap-1">
                  <Lock className="w-3.5 h-3.5" /> Đã gửi • Không thể chỉnh sửa
                </span>
              )}
            </div>
          </div>
        </CardHeader>

        <CardContent className="space-y-6">
          {!step2Done ? (
            <div className="rounded-xl border border-dashed border-border bg-background/60 p-6 text-center text-sm text-muted">
              Vui lòng chọn <strong>Đợt &amp; JD (Bước 1)</strong> và <strong>Ứng viên (Bước 2)</strong> để hiển thị danh sách kỹ năng của JD.
            </div>
          ) : contextLoading ? (
            <div className="py-10 text-center text-sm text-muted flex items-center justify-center gap-2">
              <Loader2 className="w-4 h-4 animate-spin" /> Đang tải kỹ năng yêu cầu của JD và dữ liệu đợt thực tập IOC...
            </div>
          ) : contextError ? (
            <div className="rounded-xl border border-rose-200 bg-rose-50/70 p-6 text-center space-y-2.5">
              <AlertTriangle className="w-6 h-6 text-rose-600 mx-auto" />
              <p className="text-sm font-semibold text-rose-900">
                Không thể tải thông tin đánh giá kỹ năng của JD này
              </p>
              <p className="text-xs text-rose-700">
                Ứng viên có thể chưa được ghi danh vào đúng JD nội bộ này hoặc bạn không thuộc danh sách Mentor phụ trách.
              </p>
              <Button size="sm" variant="outline" onClick={() => void refetchContext()}>
                Thử tải lại
              </Button>
            </div>
          ) : (
            <>
              {/* Submitted history banner if mentor already submitted previously for this JD */}
              {!isExistingSubmitted && (evalContext?.submittedEvaluations?.length ?? 0) > 0 && !allowNewPeriod && (
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                  <div className="text-xs text-emerald-900 space-y-0.5">
                    <p className="font-bold">
                      Đã có {evalContext!.submittedEvaluations.length} phiếu đánh giá đã gửi cho JD này.
                    </p>
                    <p>Bạn có thể xem lại phiếu cũ hoặc mở kỳ đánh giá bổ sung mới (ví dụ: Đánh giá cuối kỳ).</p>
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() =>
                        navigate(`/mentor/evaluations/${evalContext!.submittedEvaluations[0].id}`)
                      }
                    >
                      Xem phiếu đã gửi
                    </Button>
                    <Button
                      size="sm"
                      variant="primary"
                      onClick={() => {
                        setAllowNewPeriod(true);
                        setActiveEvalId(null);
                        setPeriodLabel("Đánh giá cuối kỳ");
                      }}
                    >
                      Tạo kỳ đánh giá mới
                    </Button>
                  </div>
                </div>
              )}

              {/* IOC Internship Reference Summary */}
              {evalContext?.iocSummary && (
                <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 p-4 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <Layers className="w-4 h-4 text-indigo-700" />
                      <h4 className="text-sm font-bold text-indigo-950">
                        Tham chiếu Đợt thực tập IOC: {evalContext.iocSummary.batchName || evalContext.iocSummary.batchId}
                      </h4>
                    </div>
                    {evalContext.iocSummary.finalScore != null && (
                      <span className="px-2.5 py-0.5 rounded-full bg-surface border border-indigo-200 text-xs font-bold text-indigo-700">
                        Điểm tổng kết IOC: {evalContext.iocSummary.finalScore}
                      </span>
                    )}
                  </div>
                  <div className="text-xs text-indigo-900/80 flex flex-wrap gap-x-4 gap-y-1">
                    {evalContext.iocSummary.groupName && <span>Nhóm: <strong>{evalContext.iocSummary.groupName}</strong></span>}
                    {evalContext.iocSummary.topicName && <span>Đề tài: <strong>{evalContext.iocSummary.topicName}</strong></span>}
                    <span>Task đã nghiệm thu: <strong>{evalContext.iocSummary.tasks.length}</strong></span>
                  </div>
                  {evalContext.iocSummary.tasks.length > 0 && (
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-1">
                      {evalContext.iocSummary.tasks.map((t, idx) => (
                        <div
                          key={t.taskId || idx}
                          className="rounded-lg bg-surface border border-indigo-100 px-3 py-2 text-xs flex items-center justify-between gap-2"
                        >
                          <span className="text-foreground/90 truncate">{t.title}</span>
                          {t.acceptedScore != null && (
                            <span className="font-bold text-indigo-700 shrink-0">{t.acceptedScore}đ</span>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}

              {/* Period label selector */}
              <div className="rounded-xl border border-border bg-background/60 p-4 space-y-2.5">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                  <div>
                    <p className="text-sm font-semibold text-foreground">Kỳ / Giai đoạn đánh giá</p>
                    <p className="text-xs text-muted">Phân biệt đánh giá giữa kỳ, cuối kỳ hoặc bổ sung cho cùng đợt IOC</p>
                  </div>
                  <input
                    type="text"
                    disabled={isExistingSubmitted}
                    value={periodLabel}
                    onChange={(e) => {
                      setPeriodLabel(e.target.value);
                      setIsDirty(true);
                    }}
                    className="h-9 px-3 text-sm rounded-lg border border-border bg-surface w-full sm:w-64 outline-none focus:border-primary disabled:bg-slate-100"
                  />
                </div>
                {!isExistingSubmitted && (
                  <div className="flex flex-wrap gap-2">
                    {PERIOD_PRESETS.map((preset) => (
                      <button
                        key={preset}
                        type="button"
                        onClick={() => {
                          setPeriodLabel(preset);
                          setIsDirty(true);
                        }}
                        className={cn(
                          "px-3 py-1 rounded-full text-xs font-medium border transition-colors cursor-pointer",
                          periodLabel === preset
                            ? "bg-red-50 text-primary border-primary/40 font-semibold"
                            : "bg-surface text-muted border-border hover:bg-slate-100"
                        )}
                      >
                        {preset}
                      </button>
                    ))}
                  </div>
                )}
              </div>

              {/* Live score overview */}
              {liveWeightedAvg != null && (
                <div className="flex items-center justify-between rounded-xl border border-amber-200 bg-amber-50/60 px-4 py-3">
                  <div className="flex items-center gap-2.5">
                    <Award className="w-5 h-5 text-amber-600" />
                    <div>
                      <p className="text-sm font-bold text-foreground">Điểm trung bình kỹ năng JD</p>
                      <p className="text-xs text-muted">
                        Xếp mức: <strong>{FIVE_SCALE_LABELS[scoreToFiveLevel(liveWeightedAvg)]}</strong> • Kỹ năng bắt buộc có trọng số x2
                      </p>
                    </div>
                  </div>
                  <div className="text-right">
                    <p className="text-xl font-bold text-emerald-700">
                      {scoreToFiveScale(liveWeightedAvg).toFixed(2)} / 5
                    </p>
                    <p className="text-xs text-muted">{liveWeightedAvg} / 100 điểm</p>
                  </div>
                </div>
              )}

              {/* JD SKILLS LIST */}
              {displayedSkills.length === 0 ? (
                <div className="rounded-xl border border-dashed border-amber-300 bg-amber-50 p-6 text-center text-sm text-amber-900">
                  JD này chưa được HR cấu hình kỹ năng yêu cầu (`job_skills`). Vui lòng báo HR cập nhật kỹ năng cho JD trước khi đánh giá.
                </div>
              ) : (
                <div className="space-y-4">
                  {displayedSkills.map((sk) => {
                    const currentVal = skillScores[sk.jobSkillRef];
                    const hasScore = currentVal !== undefined && !Number.isNaN(currentVal);
                    const currentFive = hasScore ? scoreToFiveLevel(currentVal) : null;
                    const meetsTarget = hasScore && currentVal >= sk.minScore;

                    return (
                      <div
                        key={sk.jobSkillRef}
                        className={cn(
                          "rounded-xl border p-4 space-y-3 transition-colors",
                          hasScore ? "border-border bg-surface" : "border-amber-200/80 bg-amber-50/20"
                        )}
                      >
                        <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                          <div className="space-y-1">
                            <div className="flex flex-wrap items-center gap-2">
                              <span className="text-sm font-bold text-foreground">{sk.skillName}</span>
                              <span
                                className={cn(
                                  "px-2 py-0.5 rounded-full text-[11px] font-semibold border",
                                  sk.required
                                    ? "bg-red-50 text-red-700 border-red-200"
                                    : "bg-slate-100 text-muted border-border"
                                )}
                              >
                                {sk.required ? "Bắt buộc" : "Ưu tiên"}
                              </span>
                              <span className="px-2 py-0.5 rounded-full text-[11px] font-medium bg-blue-50 text-blue-700 border border-blue-200">
                                Mục tiêu JD: &ge; {sk.minScore}/100
                              </span>
                              {sk.candidateCurrentScore != null && (
                                <span className="px-2 py-0.5 rounded-full text-[11px] font-medium bg-emerald-50 text-emerald-700 border border-emerald-200">
                                  Điểm hiện tại: {sk.candidateCurrentScore}/100
                                  {sk.candidateCurrentLevel ? ` (${sk.candidateCurrentLevel})` : ""}
                                </span>
                              )}
                              {!sk.mappedToCatalog && (
                                <span className="px-2 py-0.5 rounded-full text-[11px] bg-amber-50 text-amber-800 border border-amber-200">
                                  Kỹ năng mở rộng (lưu nhận xét)
                                </span>
                              )}
                            </div>
                          </div>

                          <div className="flex items-center gap-2 shrink-0">
                            <input
                              type="number"
                              min={0}
                              max={100}
                              disabled={isExistingSubmitted}
                              value={hasScore ? currentVal : ""}
                              placeholder="0-100"
                              onChange={(e) => {
                                const raw = e.target.value;
                                if (raw === "") {
                                  const next = { ...skillScores };
                                  delete next[sk.jobSkillRef];
                                  setSkillScores(next);
                                } else {
                                  const num = Math.min(100, Math.max(0, Number(raw)));
                                  setSkillScores((prev) => ({ ...prev, [sk.jobSkillRef]: num }));
                                }
                                setIsDirty(true);
                              }}
                              onBlur={() => {
                                if (isDirty && !isExistingSubmitted && Object.keys(skillScores).length > 0 && !saveDraftMutation.isPending) {
                                  saveDraftMutation.mutate(true);
                                }
                              }}
                              className="w-20 h-9 px-2.5 text-center font-bold text-sm rounded-lg border border-border bg-surface outline-none focus:border-primary disabled:bg-slate-100"
                            />
                            <span className="text-xs font-semibold text-muted">/100</span>
                            {hasScore && (
                              <span
                                className={cn(
                                  "text-[11px] font-semibold px-2 py-0.5 rounded-md",
                                  meetsTarget
                                    ? "bg-emerald-50 text-emerald-700"
                                    : "bg-amber-50 text-amber-700"
                                )}
                              >
                                {meetsTarget ? "Đạt mục tiêu" : "Dưới mục tiêu"}
                              </span>
                            )}
                          </div>
                        </div>

                        {/* Slider + 5-scale quick buttons */}
                        {!isExistingSubmitted && (
                          <div className="space-y-2">
                            <input
                              type="range"
                              min={0}
                              max={100}
                              value={hasScore ? currentVal : 0}
                              onChange={(e) => {
                                setSkillScores((prev) => ({
                                  ...prev,
                                  [sk.jobSkillRef]: Number(e.target.value),
                                }));
                                setIsDirty(true);
                              }}
                              className="w-full accent-primary cursor-pointer"
                            />
                            <div className="flex flex-wrap gap-1.5">
                              {FIVE_SCALE_LEVELS.map((lvl) => (
                                <button
                                  key={lvl}
                                  type="button"
                                  onClick={() => {
                                    setSkillScores((prev) => ({
                                      ...prev,
                                      [sk.jobSkillRef]: fiveScaleToScore(lvl),
                                    }));
                                    setIsDirty(true);
                                  }}
                                  className={cn(
                                    "px-2.5 py-1 rounded-md text-[11px] font-medium border transition-colors cursor-pointer",
                                    currentFive === lvl
                                      ? "bg-primary text-white border-primary"
                                      : "bg-background/60 text-muted border-border hover:bg-slate-100"
                                  )}
                                >
                                  {lvl}★ • {FIVE_SCALE_LABELS[lvl]}
                                </button>
                              ))}
                            </div>
                          </div>
                        )}

                        <input
                          type="text"
                          disabled={isExistingSubmitted}
                          value={skillComments[sk.jobSkillRef] || ""}
                          onChange={(e) => {
                            setSkillComments((prev) => ({
                              ...prev,
                              [sk.jobSkillRef]: e.target.value,
                            }));
                            setIsDirty(true);
                          }}
                          placeholder={`Nhận xét cụ thể về kỹ năng ${sk.skillName}...`}
                          className="w-full h-9 px-3 text-xs rounded-lg border border-border bg-background/60 focus:bg-surface outline-none focus:border-primary disabled:bg-slate-100"
                        />
                      </div>
                    );
                  })}
                </div>
              )}

              {/* Overall comment */}
              <div className="space-y-1.5">
                <label className="text-sm font-semibold text-foreground">Nhận xét tổng quan của Mentor</label>
                <textarea
                  rows={3}
                  disabled={isExistingSubmitted}
                  value={overallComment}
                  onChange={(e) => {
                    setOverallComment(e.target.value);
                    setIsDirty(true);
                  }}
                  placeholder="Nhận xét tổng thể về năng lực đáp ứng JD, thái độ làm việc trong đợt thực tập IOC và định hướng phát triển..."
                  className="w-full px-3 py-2 text-sm rounded-xl border border-border bg-surface outline-none focus:border-primary disabled:bg-slate-100"
                />
              </div>

              {/* Action bar */}
              {!isExistingSubmitted && displayedSkills.length > 0 && (
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-4 border-t border-border">
                  <div className="text-xs text-muted">
                    {missingSkillNames.length > 0 ? (
                      <span className="text-amber-700 font-medium">
                        Còn {missingSkillNames.length} kỹ năng chưa chấm: {missingSkillNames.join(", ")}
                      </span>
                    ) : (
                      <span className="text-emerald-700 font-semibold inline-flex items-center gap-1">
                        <Sparkles className="w-3.5 h-3.5" /> Đã chấm đủ {displayedSkills.length}/{displayedSkills.length} kỹ năng của JD — sẵn sàng gửi!
                      </span>
                    )}
                  </div>

                  <div className="flex items-center gap-2 shrink-0">
                    <Button
                      variant="outline"
                      isLoading={saveDraftMutation.isPending}
                      leftIcon={<Save className="w-4 h-4" />}
                      onClick={() => saveDraftMutation.mutate(false)}
                    >
                      Lưu nháp
                    </Button>
                    <Button
                      variant="primary"
                      disabled={missingSkillNames.length > 0}
                      leftIcon={<Send className="w-4 h-4" />}
                      onClick={() => setIsSubmitConfirmOpen(true)}
                    >
                      Gửi phiếu đánh giá
                    </Button>
                  </div>
                </div>
              )}
            </>
          )}
        </CardContent>
      </Card>

      {/* Confirm Submit Modal */}
      <Modal
        isOpen={isSubmitConfirmOpen}
        onClose={() => setIsSubmitConfirmOpen(false)}
        title="Xác nhận gửi phiếu đánh giá kỹ năng JD"
        size="sm"
      >
        <div className="space-y-4">
          <p className="text-sm text-muted leading-relaxed">
            Sau khi gửi, phiếu đánh giá sẽ chuyển sang trạng thái <strong>Đã gửi (SUBMITTED)</strong> và{" "}
            <strong className="text-danger">không thể chỉnh sửa</strong>. Điểm từng kỹ năng sẽ được ghi nhận là{" "}
            <strong>bằng chứng xác thực từ Mentor</strong> và cập nhật trực tiếp vào hồ sơ năng lực của ứng viên.
          </p>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setIsSubmitConfirmOpen(false)}>
              Kiểm tra lại
            </Button>
            <Button
              variant="primary"
              isLoading={submitMutation.isPending}
              leftIcon={<CheckCircle2 className="w-4 h-4" />}
              onClick={() => submitMutation.mutate()}
            >
              Xác nhận gửi
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
