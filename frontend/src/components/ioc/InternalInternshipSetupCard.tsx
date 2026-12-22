import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  ClipboardCheck,
  Loader2,
  Search,
  Sparkles,
  UserCheck,
  Users,
  X,
} from "lucide-react";
import {
  internalProposalsApi,
  type CandidateEligibilityDto,
  type CandidateLookupDto,
} from "../../api/endpoints/internalProposals.api";
import { calcInclusiveWeeks } from "../../api/endpoints/internComplaints.api";
import { evaluationApi, type EvaluationTemplateResponse } from "../../api/endpoints/evaluation.api";
import { Button } from "../common/Button";
import { cn } from "../../utils/cn";

export interface InternalInternshipSetupErrors {
  batch?: string;
  mentor?: string;
  candidates?: string;
}

interface InternalInternshipSetupCardProps {
  selectedBatchId: string;
  onBatchChange: (batch: {
    id: string;
    name: string;
    durationWeeks?: number;
    endDate?: string | null;
  }) => void;
  assignedMentorId: string;
  onMentorChange: (mentorId: string) => void;
  selectedTemplateId: string;
  onTemplateSelect: (tpl: EvaluationTemplateResponse | null) => void;
  onApplyTemplate?: (tpl: EvaluationTemplateResponse, mode: "replace" | "merge") => void;
  hasExistingSkills?: boolean;
  skillCount?: number;
  onGoToSkillsStep?: () => void;
  enrolledCandidates: CandidateLookupDto[];
  onEnrolledCandidatesChange: (updater: (prev: CandidateLookupDto[]) => CandidateLookupDto[]) => void;
  excludeJobId?: string;
  errors?: InternalInternshipSetupErrors;
  queryPrefix?: string;
  idPrefix?: string;
}

export function InternalInternshipSetupCard({
  selectedBatchId,
  onBatchChange,
  assignedMentorId,
  onMentorChange,
  selectedTemplateId,
  onTemplateSelect,
  onApplyTemplate,
  hasExistingSkills = false,
  skillCount,
  onGoToSkillsStep,
  enrolledCandidates,
  onEnrolledCandidatesChange,
  excludeJobId,
  errors,
  queryPrefix = "staff-ioc-setup",
  idPrefix = "staff-jd",
}: InternalInternshipSetupCardProps) {
  const [candidateSearch, setCandidateSearch] = useState("");

  const { data: iocBatchOptions = [] } = useQuery({
    queryKey: [queryPrefix, "ioc-batches"],
    queryFn: async () => (await internalProposalsApi.listIocBatches()).data ?? [],
  });

  const { data: mentorOptions = [] } = useQuery({
    queryKey: [queryPrefix, "mentors"],
    queryFn: async () => (await internalProposalsApi.listMentors()).data ?? [],
  });

  const selectedIocBatchObj = useMemo(
    () => iocBatchOptions.find((b) => b.id === selectedBatchId) ?? null,
    [iocBatchOptions, selectedBatchId]
  );

  const { data: batchEvaluationTemplates = [], isLoading: loadingBatchTemplates } = useQuery({
    queryKey: [queryPrefix, "batch-templates", selectedBatchId],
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

  const { data: rawCandidateEligibility = [], isFetching: loadingCandidates } = useQuery({
    queryKey: [queryPrefix, "candidate-eligibility", selectedBatchId, excludeJobId, candidateSearch],
    queryFn: async () =>
      (
        await internalProposalsApi.listCandidateEligibility({
          batchId: selectedBatchId || undefined,
          jobId: excludeJobId || undefined,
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

  return (
    <div className="rounded-xl border border-indigo-200 bg-indigo-50/40 p-4 space-y-4">
      <div className="flex items-center gap-2 text-indigo-950">
        <UserCheck className="h-4 w-4 text-indigo-600" />
        <h3 className="text-sm font-bold">Thiết lập Thực tập Nội bộ (Private JD &amp; IOC)</h3>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <div className="space-y-1.5">
          <label htmlFor={`${idPrefix}-batch`} className="block text-sm font-medium text-foreground">
            1. Đợt thực tập IOC <span className="text-danger">*</span>
          </label>
          <select
            id={`${idPrefix}-batch`}
            value={selectedBatchId}
            onChange={(e) => {
              const val = e.target.value;
              const found = iocBatchOptions.find((b) => b.id === val);
              const durationWeeks =
                found?.durationWeeks ?? calcInclusiveWeeks(found?.startDate, found?.endDate) ?? undefined;
              onBatchChange({
                id: val,
                name: found ? found.name : val,
                durationWeeks,
                endDate: found?.endDate ?? null,
              });
            }}
            className={cn(
              "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none",
              errors?.batch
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
          {errors?.batch && <p className="text-xs text-danger font-medium">{errors.batch}</p>}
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
          <label htmlFor={`${idPrefix}-mentor`} className="block text-sm font-medium text-foreground">
            2. Giảng viên / Mentor phụ trách <span className="text-danger">*</span>
          </label>
          <select
            id={`${idPrefix}-mentor`}
            value={assignedMentorId}
            onChange={(e) => onMentorChange(e.target.value)}
            className={cn(
              "w-full h-10 px-3 text-sm rounded-lg border bg-white text-foreground outline-none",
              errors?.mentor
                ? "border-danger ring-2 ring-danger/20"
                : "border-border focus:border-primary"
            )}
          >
            <option value="">-- Chọn Giảng viên / Mentor phụ trách --</option>
            {mentorOptions.map((m) => (
              <option key={m.id} value={m.id}>
                {m.fullName} ({m.email})
              </option>
            ))}
          </select>
          {errors?.mentor && <p className="text-xs text-danger font-medium">{errors.mentor}</p>}
        </div>
      </div>

      {/* Mẫu đánh giá năng lực theo Đợt thực tập */}
      <div className="rounded-xl border border-indigo-200/80 bg-white p-3.5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <label htmlFor={`${idPrefix}-template`} className="flex items-center gap-1.5 text-sm font-semibold text-indigo-950">
            <ClipboardCheck className="h-4 w-4 text-indigo-600" />
            3. Mẫu đánh giá năng lực theo Đợt thực tập (tùy chọn)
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
                id={`${idPrefix}-template`}
                disabled={loadingBatchTemplates}
                value={selectedTemplateId}
                onChange={(e) => {
                  const tplId = e.target.value;
                  if (!tplId) {
                    onTemplateSelect(null);
                    return;
                  }
                  const tpl = batchEvaluationTemplates.find((t) => t.id === tplId) ?? null;
                  onTemplateSelect(tpl);
                }}
                className="flex-1 h-10 px-3 text-sm rounded-lg border border-border bg-white text-foreground outline-none focus:border-primary"
              >
                <option value="">-- Không chọn mẫu (giữ nguyên kỹ năng JD) --</option>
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

              {selectedTemplateObj && onApplyTemplate && (
                <div className="flex items-center gap-1.5 shrink-0">
                  <Button
                    type="button"
                    size="sm"
                    variant="primary"
                    leftIcon={<Sparkles className="h-3.5 w-3.5" />}
                    onClick={() => onApplyTemplate(selectedTemplateObj, "replace")}
                  >
                    Nạp theo mẫu
                  </Button>
                  {hasExistingSkills && (
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      onClick={() => onApplyTemplate(selectedTemplateObj, "merge")}
                    >
                      Gộp thêm
                    </Button>
                  )}
                </div>
              )}
            </div>

            {selectedTemplateObj && (
              <div className="space-y-2 pt-1">
                {onGoToSkillsStep && skillCount != null && (
                  <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                    <span className="font-semibold text-indigo-950">
                      Tiêu chí trong mẫu ({selectedTemplateObj.criteria?.length ?? 0}):
                    </span>
                    <button
                      type="button"
                      onClick={onGoToSkillsStep}
                      className="font-semibold text-indigo-700 hover:underline cursor-pointer"
                    >
                      Xem &amp; chỉnh ở Bước 2 ({skillCount} kỹ năng) →
                    </button>
                  </div>
                )}
                <div className="flex flex-wrap gap-1.5">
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
              </div>
            )}
          </>
        )}
      </div>

      {/* Multi-select Ứng viên (tự động lọc bỏ người đã tham gia thực tập) */}
      <div
        id={`${idPrefix}-candidates`}
        className={cn(
          "space-y-2 rounded-xl transition-all",
          errors?.candidates && "p-2.5 -m-2.5 border border-danger bg-rose-50/40 ring-2 ring-danger/15"
        )}
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <label
            htmlFor={`${idPrefix}-candidates-search`}
            className="flex items-center gap-1.5 text-sm font-medium text-foreground"
          >
            <Users className="h-4 w-4 text-indigo-600" />
            4. Danh sách ứng viên tham gia JD &amp; Đợt thực tập ({enrolledCandidates.length}){" "}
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
                  aria-label={`Bỏ chọn ${c.fullName || c.email}`}
                  onClick={() =>
                    onEnrolledCandidatesChange((prev) => prev.filter((x) => x.userId !== c.userId))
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
            id={`${idPrefix}-candidates-search`}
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
                        onEnrolledCandidatesChange((prev) =>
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
        {errors?.candidates && <p className="text-xs text-danger font-medium">{errors.candidates}</p>}
      </div>
    </div>
  );
}
