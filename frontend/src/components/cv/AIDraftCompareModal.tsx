import { useEffect, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, Check, History, Loader2, RefreshCw, Sparkles, X } from "lucide-react";
import { Button } from "../common/Button";
import { Badge } from "../common/Badge";
import {
  acceptAIDraft,
  createAIDraft,
  discardAIDraft,
  getAIDraftHistory,
  type AIDraftResponse,
  type AIDraftSection,
} from "../../api/endpoints/aiDraft.api";
import { api } from "../../api/client";
import { profileApi } from "../../api/endpoints/profile.api";
import { candidateKeys } from "../../api/queryKeys";
import { useAuthStore } from "../../store/useAuthStore";

interface JobSkillOption {
  skillId?: string;
  skillName?: string;
  required?: boolean;
}

interface JobOption {
  id: string;
  title: string;
  companyName?: string;
  requiredSkills?: string[];
  jobSkills?: JobSkillOption[];
}

interface ProjectOption {
  id: string;
  name: string;
  role?: string;
  description?: string;
  techStack?: string;
}

interface AIDraftCompareModalProps {
  open: boolean;
  cvId: string;
  section: AIDraftSection;
  sectionTitle: string;
  projectId?: string | null;
  projects?: ProjectOption[];
  targetPosition?: string | null;
  currentText: string;
  onClose: () => void;
  onAccepted: () => void;
}

function extractWarnedTokens(warnings: string[]): string[] {
  const tokens: string[] = [];
  for (const w of warnings) {
    const idx = w.indexOf(":");
    const raw = (idx >= 0 ? w.slice(idx + 1) : w).trim();
    if (raw) {
      tokens.push(raw);
    }
  }
  return Array.from(new Set(tokens)).sort((a, b) => b.length - a.length);
}

function escapeRegExp(str: string): string {
  return str.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function HighlightedOutput({ text, warnings }: { text: string; warnings: string[] }) {
  const tokens = useMemo(() => extractWarnedTokens(warnings), [warnings]);
  if (!text) {
    return <span className="text-muted italic">Chưa có nội dung</span>;
  }
  if (tokens.length === 0) {
    return <span className="whitespace-pre-wrap">{text}</span>;
  }
  const regex = new RegExp(`(${tokens.map(escapeRegExp).join("|")})`, "gi");
  const parts = text.split(regex);
  return (
    <span className="whitespace-pre-wrap">
      {parts.map((part, idx) => {
        const isWarned = tokens.some((t) => t.toLowerCase() === part.toLowerCase());
        return isWarned ? (
          <mark
            key={idx}
            className="bg-amber-200 text-amber-950 px-1 py-0.5 rounded font-medium border border-amber-400"
            title="Chi tiết chưa tìm thấy trong dữ liệu hồ sơ"
          >
            {part}
          </mark>
        ) : (
          <span key={idx}>{part}</span>
        );
      })}
    </span>
  );
}

export function AIDraftCompareModal({
  open,
  cvId,
  section,
  sectionTitle,
  projectId,
  projects,
  targetPosition,
  currentText,
  onClose,
  onAccepted,
}: AIDraftCompareModalProps) {
  const queryClient = useQueryClient();
  const { user } = useAuthStore();
  const [activeProjectId, setActiveProjectId] = useState<string>(projectId ?? "");
  const [activeDraft, setActiveDraft] = useState<AIDraftResponse | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [showHistory, setShowHistory] = useState(false);

  const { data: jobsData } = useQuery({
    queryKey: ["ai-draft-jobs"],
    queryFn: async () => {
      const res = await api.get<{ items?: JobOption[] }>("/jobs", { params: { page: 0, size: 200 } });
      const data = res.data as unknown;
      if (data && typeof data === "object" && "items" in data && Array.isArray((data as { items: JobOption[] }).items)) {
        return (data as { items: JobOption[] }).items;
      }
      return Array.isArray(data) ? (data as JobOption[]) : [];
    },
    enabled: open,
    staleTime: 5 * 60 * 1000,
  });

  const matchedJobByTargetPosition = useMemo(() => {
    const list = jobsData ?? [];
    const target = targetPosition?.trim().toLowerCase();
    if (!target || list.length === 0) return null;
    const exact = list.find((j) => j.title.trim().toLowerCase() === target);
    if (exact) return exact;
    const includes = list.find(
      (j) => j.title.toLowerCase().includes(target) || target.includes(j.title.toLowerCase()),
    );
    if (includes) return includes;
    const tokens = target.split(/\s+/).filter((t) => t.length >= 2);
    let best: JobOption | null = null;
    let bestScore = 0;
    for (const j of list) {
      const lower = j.title.toLowerCase();
      const score = tokens.reduce((acc, tk) => (lower.includes(tk) ? acc + 1 : acc), 0);
      if (score > bestScore) {
        bestScore = score;
        best = j;
      }
    }
    return bestScore > 0 ? best : null;
  }, [jobsData, targetPosition]);

  const effectiveJobId = matchedJobByTargetPosition?.id ?? undefined;
  const selectedJob = matchedJobByTargetPosition;

  const { data: mySkillsRes } = useQuery({
    queryKey: candidateKeys.skills.byUser(user?.id),
    queryFn: () => profileApi.getMySkills(),
    enabled: open && Boolean(user?.id),
    staleTime: 5 * 60 * 1000,
  });

  const verifiedSkillTokens = useMemo(() => {
    const tokens = new Set<string>();
    for (const sk of mySkillsRes?.data ?? []) {
      if (sk.verifiedScore != null) {
        if (sk.skillName) tokens.add(sk.skillName.trim().toLowerCase());
        if (sk.skillCode) tokens.add(sk.skillCode.trim().toLowerCase());
      }
    }
    return tokens;
  }, [mySkillsRes]);

  const selectedJobSkills = useMemo<JobSkillOption[]>(() => {
    if (!selectedJob) return [];
    if (selectedJob.jobSkills && selectedJob.jobSkills.length > 0) {
      return selectedJob.jobSkills;
    }
    return (selectedJob.requiredSkills ?? []).map((sk) => ({ skillName: sk, required: true }));
  }, [selectedJob]);

  const matchedJobSkillsCount = useMemo(() => {
    if (selectedJobSkills.length === 0 || verifiedSkillTokens.size === 0) return 0;
    return selectedJobSkills.filter((js) => {
      const nameMatch = js.skillName && verifiedSkillTokens.has(js.skillName.trim().toLowerCase());
      const idMatch = js.skillId && verifiedSkillTokens.has(js.skillId.trim().toLowerCase());
      return Boolean(nameMatch || idMatch);
    }).length;
  }, [selectedJobSkills, verifiedSkillTokens]);

  const { data: history = [] } = useQuery({
    queryKey: ["ai-drafts", cvId],
    queryFn: () => getAIDraftHistory(cvId),
    enabled: open && !!cvId,
  });

  const sortedProjects = useMemo(() => {
    const list = [...(projects ?? [])];
    if (!targetPosition?.trim()) return list;
    const tokens = targetPosition
      .toLowerCase()
      .split(/\s+/)
      .filter((t) => t.length >= 2);
    const scoreProj = (p: ProjectOption) => {
      const hay = `${p.name || ""} ${p.role || ""} ${p.techStack || ""} ${p.description || ""}`.toLowerCase();
      return tokens.reduce((acc, tk) => (hay.includes(tk) ? acc + 1 : acc), 0);
    };
    return list.sort((a, b) => scoreProj(b) - scoreProj(a));
  }, [projects, targetPosition]);

  const effectiveProjectId =
    section === "PROJECT" ? activeProjectId || projectId || sortedProjects[0]?.id || null : null;

  const activeProject = useMemo(
    () => sortedProjects.find((p) => p.id === effectiveProjectId) ?? null,
    [sortedProjects, effectiveProjectId],
  );

  const effectiveCurrentText =
    section === "PROJECT" && activeProject ? activeProject.description || "" : currentText;

  const effectiveTitle =
    section === "PROJECT" && activeProject ? `Dự án: ${activeProject.name}` : sectionTitle;

  const filteredHistory = useMemo(
    () =>
      history.filter(
        (d) =>
          d.section === section &&
          (section !== "PROJECT" || !effectiveProjectId || d.projectId === effectiveProjectId),
      ),
    [history, section, effectiveProjectId],
  );

  const generateMutation = useMutation({
    mutationFn: ({ jobId, projId }: { jobId?: string; projId?: string | null }) =>
      createAIDraft(cvId, {
        section,
        projectId: section === "PROJECT" ? (projId ?? effectiveProjectId ?? null) : null,
        jobId: jobId || null,
      }),
    onSuccess: (draft) => {
      setActiveDraft(draft);
      setErrorMessage(null);
      queryClient.setQueryData<AIDraftResponse[]>(["ai-drafts", cvId], (prev = []) => [
        draft,
        ...prev.filter((d) => d.id !== draft.id),
      ]);
      queryClient.invalidateQueries({ queryKey: ["ai-drafts", cvId] });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string; detail?: string } } })?.response?.data?.message ||
        (err as { response?: { data?: { detail?: string } } })?.response?.data?.detail ||
        "Không thể tạo bản nháp AI. Vui lòng thử lại.";
      setErrorMessage(msg);
    },
  });

  const acceptMutation = useMutation({
    mutationFn: (draftId: string) => acceptAIDraft(draftId),
    onSuccess: (updated) => {
      setActiveDraft(updated);
      setErrorMessage(null);
      queryClient.invalidateQueries({ queryKey: ["ai-drafts", cvId] });
      onAccepted();
      onClose();
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string; detail?: string } } })?.response?.data?.message ||
        "Không thể áp dụng bản nháp vào CV.";
      setErrorMessage(msg);
    },
  });

  const discardMutation = useMutation({
    mutationFn: (draftId: string) => discardAIDraft(draftId),
    onSuccess: (updated) => {
      setActiveDraft(updated);
      setErrorMessage(null);
      queryClient.invalidateQueries({ queryKey: ["ai-drafts", cvId] });
      onClose();
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string; detail?: string } } })?.response?.data?.message ||
        "Không thể bỏ bản nháp.";
      setErrorMessage(msg);
    },
  });

  useEffect(() => {
    if (open && cvId) {
      const initialProjId = section === "PROJECT" ? projectId || sortedProjects[0]?.id || "" : "";
      setActiveProjectId(initialProjId);
      setActiveDraft(null);
      setErrorMessage(null);
      generateMutation.mutate({ jobId: effectiveJobId, projId: initialProjId || null });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, cvId, section, projectId]);

  if (!open) return null;

  const isBusy = generateMutation.isPending || acceptMutation.isPending || discardMutation.isPending;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
      <div className="w-full max-w-4xl rounded-xl bg-white shadow-2xl border border-border flex flex-col max-h-[90vh]">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border">
          <div className="flex items-center gap-2">
            <div className="p-2 rounded-lg bg-primary/10 text-primary">
              <Sparkles className="h-5 w-5" />
            </div>
            <div>
              <h3 className="text-lg font-semibold text-foreground">AI viết giúp: {effectiveTitle}</h3>
              <p className="text-xs text-muted">
                Chỉ sử dụng dữ liệu đã xác thực từ hồ sơ của bạn (kỹ năng, dự án, thực tập, học vấn)
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted hover:text-foreground hover:bg-slate-100"
            aria-label="Đóng"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Body */}
        <div className="p-6 overflow-y-auto space-y-4 flex-1">
          {/* Project selector, target position & actions */}
          {(() => {
            const hasProjectSelector = section === "PROJECT" && sortedProjects.length > 0;
            const renderActionButtons = (stacked: boolean) => (
              <div className={stacked ? "flex flex-col items-stretch gap-2 shrink-0" : "flex items-center gap-2 shrink-0"}>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className={stacked ? "w-full justify-center" : undefined}
                  onClick={() => generateMutation.mutate({ jobId: effectiveJobId, projId: effectiveProjectId })}
                  disabled={isBusy}
                  leftIcon={
                    generateMutation.isPending ? (
                      <Loader2 className="h-4 w-4 animate-spin" />
                    ) : (
                      <RefreshCw className="h-4 w-4" />
                    )
                  }
                >
                  Viết lại
                </Button>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className={stacked ? "w-full justify-center" : undefined}
                  onClick={() => setShowHistory((prev) => !prev)}
                  leftIcon={<History className="h-4 w-4" />}
                >
                  Lịch sử ({filteredHistory.length})
                </Button>
              </div>
            );

            return (
              <div className="bg-slate-50 p-3 rounded-lg border border-border space-y-2.5">
                {hasProjectSelector ? (
                  <div className="flex flex-col md:flex-row md:items-stretch justify-between gap-4">
                    {targetPosition?.trim() && (
                      <div className="flex flex-col justify-between pt-1 pb-2.5 shrink-0">
                        <span className="text-xs text-muted">Vị trí mục tiêu</span>
                        <span className="text-sm font-semibold text-foreground">{targetPosition.trim()}</span>
                      </div>
                    )}
                    <div className="flex-1 min-w-0 flex flex-col justify-between">
                      <label className="block text-xs font-medium text-foreground mb-1">
                        Chọn dự án (mặc định sát vị trí nhất)
                      </label>
                      <select
                        value={effectiveProjectId ?? ""}
                        onChange={(e) => {
                          const nextProjId = e.target.value;
                          setActiveProjectId(nextProjId);
                          generateMutation.mutate({ jobId: effectiveJobId, projId: nextProjId || null });
                        }}
                        disabled={isBusy}
                        className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                      >
                        {sortedProjects.map((proj) => (
                          <option key={proj.id} value={proj.id}>
                            {proj.name} {proj.role ? `(${proj.role})` : ""}
                          </option>
                        ))}
                      </select>
                    </div>
                    {renderActionButtons(true)}
                  </div>
                ) : (
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    {targetPosition?.trim() ? (
                      <div className="flex items-center gap-2 text-sm min-w-0">
                        <span className="text-muted shrink-0">Vị trí mục tiêu:</span>
                        <span className="font-semibold text-foreground truncate">{targetPosition.trim()}</span>
                      </div>
                    ) : (
                      <div />
                    )}
                    {renderActionButtons(false)}
                  </div>
                )}
                {selectedJobSkills.length > 0 && mySkillsRes?.data && matchedJobSkillsCount === 0 && (
                  <p className="text-xs text-amber-800 bg-amber-50 border border-amber-200 rounded-md px-2.5 py-1.5">
                    Hồ sơ chưa có kỹ năng/dự án khớp với vị trí này — bản nháp chỉ dựa trên năng lực sẵn có. Bạn có thể chọn vị trí sát ngành hơn hoặc cập nhật thêm kỹ năng/dự án trước khi viết CV.
                  </p>
                )}
              </div>
            );
          })()}

          {errorMessage && (
            <div className="p-3 rounded-lg bg-rose-50 border border-rose-200 text-rose-700 text-sm">
              {errorMessage}
            </div>
          )}

          {/* 2-Column Comparison Box */}
          <div className="grid md:grid-cols-2 gap-4">
            <div className="rounded-lg border border-border bg-slate-50 p-4 flex flex-col">
              <div className="flex items-center justify-between mb-2 pb-2 border-b border-border">
                <span className="text-sm font-semibold text-foreground">Hiện tại</span>
                <Badge variant="outline" size="sm">Bản gốc</Badge>
              </div>
              <div className="text-sm text-foreground/80 whitespace-pre-wrap flex-1 min-h-[160px]">
                {effectiveCurrentText?.trim() ? effectiveCurrentText : <span className="text-muted italic">Chưa có nội dung</span>}
              </div>
            </div>

            <div className="rounded-lg border border-primary/30 bg-primary/5 p-4 flex flex-col">
              <div className="flex items-center justify-between mb-2 pb-2 border-b border-primary/20">
                <span className="text-sm font-semibold text-foreground flex items-center gap-1.5">
                  <Sparkles className="h-4 w-4 text-primary" />
                  AI đề xuất
                </span>
                {activeDraft && (
                  <Badge
                    variant={
                      activeDraft.warnings?.length > 0
                        ? "warning"
                        : activeDraft.status === "ACCEPTED"
                          ? "verified"
                          : "default"
                    }
                    size="sm"
                  >
                    {activeDraft.warnings?.length > 0
                      ? `${activeDraft.warnings.length} cảnh báo`
                      : "Khớp dữ liệu hồ sơ"}
                  </Badge>
                )}
              </div>
              <div className="text-sm text-foreground flex-1 min-h-[160px]">
                {generateMutation.isPending ? (
                  <div className="flex items-center justify-center h-full gap-2 text-muted">
                    <Loader2 className="h-5 w-5 animate-spin text-primary" />
                    <span>Đang tổng hợp dữ liệu hồ sơ và viết bản nháp...</span>
                  </div>
                ) : activeDraft ? (
                  <HighlightedOutput text={activeDraft.output} warnings={activeDraft.warnings || []} />
                ) : (
                  <span className="text-muted italic">Nhấn "Viết lại" để tạo bản nháp</span>
                )}
              </div>
            </div>
          </div>

          {/* Warnings Panel */}
          {activeDraft && activeDraft.warnings && activeDraft.warnings.length > 0 && (
            <div className="rounded-lg border border-amber-300 bg-amber-50 p-3 space-y-1.5">
              <div className="flex items-center gap-2 text-amber-900 font-medium text-sm">
                <AlertTriangle className="h-4 w-4 text-amber-600 shrink-0" />
                <span>Cảnh báo kiểm chứng dữ liệu (đã tô vàng trong bản đề xuất)</span>
              </div>
              <ul className="list-disc list-inside text-xs text-amber-900 space-y-0.5">
                {activeDraft.warnings.map((w, idx) => (
                  <li key={idx}>{w}</li>
                ))}
              </ul>
            </div>
          )}

          {/* History Panel */}
          {showHistory && (
            <div className="rounded-lg border border-border p-3 space-y-2 bg-slate-50">
              <p className="text-xs font-semibold text-foreground">Lịch sử bản nháp gần đây</p>
              {filteredHistory.length === 0 ? (
                <p className="text-xs text-muted">Chưa có bản nháp nào.</p>
              ) : (
                <div className="space-y-2 max-h-40 overflow-y-auto">
                  {filteredHistory.map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => setActiveDraft(item)}
                      className="w-full text-left p-2 rounded border border-border bg-white hover:border-primary/50 transition-colors"
                    >
                      <div className="flex items-center justify-between text-xs mb-1">
                        <span className="font-medium text-foreground">
                          {new Date(item.createdAt).toLocaleString("vi-VN")}
                        </span>
                        <div className="flex items-center gap-1.5">
                          {item.warnings?.length > 0 && (
                            <Badge variant="warning" size="sm">{item.warnings.length} cảnh báo</Badge>
                          )}
                          <Badge variant="outline" size="sm">{item.status}</Badge>
                        </div>
                      </div>
                      <p className="text-xs text-muted line-clamp-2">{item.output}</p>
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-end gap-2 px-6 py-4 border-t border-border bg-slate-50 rounded-b-xl">
          <Button
            type="button"
            variant="outline"
            onClick={() => activeDraft && discardMutation.mutate(activeDraft.id)}
            disabled={!activeDraft || activeDraft.status !== "DRAFT" || isBusy}
            isLoading={discardMutation.isPending}
            leftIcon={<X className="h-4 w-4" />}
          >
            Bỏ
          </Button>
          <Button
            type="button"
            variant="outline"
            onClick={() => generateMutation.mutate({ jobId: effectiveJobId, projId: effectiveProjectId })}
            disabled={isBusy}
            isLoading={generateMutation.isPending}
            leftIcon={<RefreshCw className="h-4 w-4" />}
          >
            Viết lại
          </Button>
          <Button
            type="button"
            variant="primary"
            onClick={() => activeDraft && acceptMutation.mutate(activeDraft.id)}
            disabled={!activeDraft || activeDraft.status !== "DRAFT" || isBusy}
            isLoading={acceptMutation.isPending}
            leftIcon={<Check className="h-4 w-4" />}
          >
            Dùng bản này
          </Button>
        </div>
      </div>
    </div>
  );
}
