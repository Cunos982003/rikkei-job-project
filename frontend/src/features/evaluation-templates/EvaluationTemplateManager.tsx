import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  CalendarDays,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Copy,
  Edit3,
  FileText,
  FolderKanban,
  Globe,
  Layers,
  Loader2,
  Lock,
  Plus,
  Power,
  RefreshCw,
  Search,
  Trash2,
} from "lucide-react";
import { toast } from "sonner";
import { confirmAction } from "../../store/useConfirmStore";

import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Modal } from "../../components/common/Modal";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../../components/common/Card";
import { Badge } from "../../components/common/Badge";
import {
  adminEvaluationTemplateApi,
  staffEvaluationTemplateApi,
  type EvaluationCriteria,
  type EvaluationTemplate,
} from "../../api/endpoints/admin-management.api";
import { evaluationApi, type SkillCatalogOption } from "../../api/endpoints/evaluation.api";
import { internshipsApi, type InternshipBatch } from "../../api/endpoints/internships.api";
import { EVALUATION_CATEGORY_ORDER, groupCriteriaByCategory } from "../profile/utils/evaluationUtils";
import { useAuthStore } from "../../store/useAuthStore";
import { shouldToastInCatch } from "@/utils/jobSafety";

interface EvaluationTemplateManagerProps {
  mode: "ADMIN" | "STAFF";
  onDataChanged?: () => void;
  refreshSignal?: number;
}

type StatusFilter = "ALL" | "READY" | "EMPTY" | "INACTIVE";
type ContextFilter = "ALL" | "INTERNSHIP" | "INTERVIEW";
type TemplateScope =
  | { kind: "BATCH"; batchId: string; batchName: string; startDate?: string | null; endDate?: string | null; durationWeeks?: number | null }
  | { kind: "GLOBAL" };

function formatShortDate(value?: string | null): string {
  if (!value) return "";
  const d = new Date(value.slice(0, 10) + "T00:00:00");
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleDateString("vi-VN");
}

interface QuarterMeta {
  key: string;
  label: string;
  rangeHint: string;
  sortOrder: number;
}

function resolveBatchQuarter(batch: InternshipBatch): QuarterMeta {
  const raw = batch.startDate || batch.endDate;
  if (raw) {
    const d = new Date(raw.slice(0, 10) + "T00:00:00");
    if (!Number.isNaN(d.getTime())) {
      const year = d.getFullYear();
      const quarter = Math.floor(d.getMonth() / 3) + 1;
      const rangeHints: Record<number, string> = {
        1: "Thg 1 – Thg 3",
        2: "Thg 4 – Thg 6",
        3: "Thg 7 – Thg 9",
        4: "Thg 10 – Thg 12",
      };
      return {
        key: `${year}-Q${quarter}`,
        label: `Quý ${quarter} / ${year}`,
        rangeHint: rangeHints[quarter] ?? "",
        sortOrder: year * 10 + quarter,
      };
    }
  }
  return {
    key: "UNSCHEDULED",
    label: "Chưa xếp lịch",
    rangeHint: "Chưa có ngày",
    sortOrder: -1,
  };
}

function extractErrorMessage(err: unknown, fallback: string): string {
  const e = err as { response?: { data?: { message?: string } }; message?: string };
  return e?.response?.data?.message || e?.message || fallback;
}

export function EvaluationTemplateManager({ mode, onDataChanged, refreshSignal }: EvaluationTemplateManagerProps) {
  const currentUserId = useAuthStore((s) => s.user?.id ?? null);
  const isAdmin = mode === "ADMIN";
  const templateApi = isAdmin ? adminEvaluationTemplateApi : staffEvaluationTemplateApi;

  const [templates, setTemplates] = useState<EvaluationTemplate[]>([]);
  const [batches, setBatches] = useState<InternshipBatch[]>([]);
  const [skills, setSkills] = useState<SkillCatalogOption[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const [selectedScope, setSelectedScope] = useState<TemplateScope | null>(null);
  const [selectedQuarterKey, setSelectedQuarterKey] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [contextFilter, setContextFilter] = useState<ContextFilter>("ALL");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");

  // Clone standard template modal
  const [showCloneModal, setShowCloneModal] = useState(false);
  const [cloneSourceId, setCloneSourceId] = useState<string>("");
  const [cloneCustomName, setCloneCustomName] = useState<string>("");

  // Template create/edit modal
  const [showTemplateModal, setShowTemplateModal] = useState(false);
  const [editingTemplate, setEditingTemplate] = useState<EvaluationTemplate | null>(null);
  const [templateForm, setTemplateForm] = useState<{
    name: string;
    position: string;
    context: "INTERNSHIP" | "INTERVIEW";
    description: string;
    active: boolean;
  }>({
    name: "",
    position: "",
    context: "INTERNSHIP",
    description: "",
    active: true,
  });

  // Criteria create/edit modal
  const [showCriteriaModal, setShowCriteriaModal] = useState(false);
  const [editingCriteria, setEditingCriteria] = useState<EvaluationCriteria | null>(null);
  const [criteriaForm, setCriteriaForm] = useState<{
    skillId: string;
    category: string;
    description: string;
    weight: string;
    minScore: string;
    required: boolean;
  }>({
    skillId: "",
    category: EVALUATION_CATEGORY_ORDER[0],
    description: "",
    weight: "20",
    minScore: "0",
    required: true,
  });

  const loadData = useCallback(async (preferredId?: string) => {
    setLoading(true);
    try {
      const [tplList, skillList, batchRes] = await Promise.all([
        templateApi.getAll(),
        evaluationApi.getSkillCatalog(),
        internshipsApi.getInternshipBatches().catch(() => ({ data: [] as InternshipBatch[] })),
      ]);
      setTemplates(tplList);
      setSkills(skillList);
      setBatches(batchRes?.data ?? []);
      setSelectedId((prev) => {
        const target = preferredId ?? prev;
        if (target && tplList.some((t) => t.id === target)) {
          return target;
        }
        return prev;
      });
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể tải danh sách mẫu đánh giá"));
      }
    } finally {
      setLoading(false);
    }
  }, [templateApi]);

  useEffect(() => {
    let active = true;
    void Promise.resolve().then(() => {
      if (active) {
        return loadData();
      }
    });
    return () => {
      active = false;
    };
  }, [loadData, refreshSignal]);

  const templateCountByBatch = useMemo(() => {
    const map = new Map<string, number>();
    let globalCount = 0;
    for (const t of templates) {
      if (t.batchId && t.batchId.trim()) {
        const key = t.batchId.trim().toLowerCase();
        map.set(key, (map.get(key) ?? 0) + 1);
      } else {
        globalCount++;
      }
    }
    return { map, globalCount };
  }, [templates]);

  const globalTemplatesForClone = useMemo(
    () => templates.filter((t) => (!t.batchId || !t.batchId.trim()) && (t.context ?? "INTERNSHIP") === "INTERNSHIP"),
    [templates]
  );

  // Phân trang / nhóm các Đợt thực tập IOC theo Quý (mới nhất trước)
  const quarterPages = useMemo(() => {
    const map = new Map<string, { meta: QuarterMeta; batches: InternshipBatch[] }>();
    for (const b of batches) {
      const meta = resolveBatchQuarter(b);
      if (!map.has(meta.key)) {
        map.set(meta.key, { meta, batches: [] });
      }
      map.get(meta.key)!.batches.push(b);
    }
    return Array.from(map.values())
      .map((entry) => ({
        ...entry,
        batches: [...entry.batches].sort((a, b) =>
          (b.startDate || "").localeCompare(a.startDate || "")
        ),
      }))
      .sort((a, b) => b.meta.sortOrder - a.meta.sortOrder);
  }, [batches]);

  const activeQuarterKey = useMemo(() => {
    if (selectedQuarterKey === "ALL") return "ALL";
    if (selectedQuarterKey && quarterPages.some((q) => q.meta.key === selectedQuarterKey)) {
      return selectedQuarterKey;
    }
    return quarterPages[0]?.meta.key ?? "ALL";
  }, [selectedQuarterKey, quarterPages]);

  const activeQuarterIndex = useMemo(
    () => quarterPages.findIndex((q) => q.meta.key === activeQuarterKey),
    [quarterPages, activeQuarterKey]
  );

  const visibleBatches = useMemo(() => {
    if (activeQuarterKey === "ALL") return batches;
    return quarterPages.find((q) => q.meta.key === activeQuarterKey)?.batches ?? [];
  }, [activeQuarterKey, quarterPages, batches]);

  const scopedTemplates = useMemo(() => {
    if (!selectedScope) return [];
    if (selectedScope.kind === "GLOBAL") {
      return templates.filter((t) => !t.batchId || !t.batchId.trim());
    }
    const target = selectedScope.batchId.trim().toLowerCase();
    return templates.filter((t) => (t.batchId ?? "").trim().toLowerCase() === target);
  }, [templates, selectedScope]);

  const filteredTemplates = useMemo(() => {
    const q = search.trim().toLowerCase();
    return scopedTemplates.filter((t) => {
      const criteriaCount = t.criteria?.length ?? 0;
      const isActive = t.active !== false;
      if (selectedScope?.kind === "GLOBAL" && contextFilter !== "ALL" && (t.context ?? "INTERNSHIP") !== contextFilter) {
        return false;
      }
      if (statusFilter === "READY" && (!isActive || criteriaCount === 0)) {
        return false;
      }
      if (statusFilter === "EMPTY" && criteriaCount > 0) {
        return false;
      }
      if (statusFilter === "INACTIVE" && isActive) {
        return false;
      }
      if (q) {
        const haystack = `${t.name} ${t.position ?? ""} ${t.description ?? ""}`.toLowerCase();
        if (!haystack.includes(q)) return false;
      }
      return true;
    });
  }, [scopedTemplates, selectedScope, search, contextFilter, statusFilter]);

  const selectedTemplate = useMemo(
    () => scopedTemplates.find((t) => t.id === selectedId) ?? filteredTemplates[0] ?? null,
    [scopedTemplates, selectedId, filteredTemplates]
  );

  const groupedCriteria = useMemo(
    () => groupCriteriaByCategory(selectedTemplate?.criteria ?? []),
    [selectedTemplate]
  );

  const totalWeight = useMemo(() => {
    const list = selectedTemplate?.criteria ?? [];
    return Math.round(list.reduce((sum, c) => sum + Number(c.weight || 0), 0) * 100) / 100;
  }, [selectedTemplate]);

  const availableSkillsForAdd = useMemo(() => {
    const usedIds = new Set((selectedTemplate?.criteria ?? []).map((c) => c.skillId));
    return skills.filter((s) => !usedIds.has(s.id));
  }, [skills, selectedTemplate]);

  const canDeleteTemplate = (tpl: EvaluationTemplate) => {
    if (isAdmin) return true;
    return Boolean(tpl.createdBy && currentUserId && tpl.createdBy === currentUserId);
  };

  const openCreateTemplate = () => {
    if (!selectedScope) {
      toast.error("Vui lòng chọn một Đợt thực tập IOC trước khi tạo mẫu đánh giá");
      return;
    }
    setEditingTemplate(null);
    setTemplateForm({
      name: "",
      position: "",
      context: "INTERNSHIP",
      description: "",
      active: true,
    });
    setShowTemplateModal(true);
  };

  const openCloneFromGlobalModal = () => {
    if (!selectedScope || selectedScope.kind !== "BATCH") return;
    const firstGlobal = globalTemplatesForClone[0];
    setCloneSourceId(firstGlobal?.id ?? "");
    setCloneCustomName(firstGlobal ? `${firstGlobal.name} (${selectedScope.batchId})` : "");
    setShowCloneModal(true);
  };

  const handleCloneToBatch = async () => {
    if (!selectedScope || selectedScope.kind !== "BATCH") return;
    if (!cloneSourceId) {
      toast.error("Vui lòng chọn một mẫu chuẩn để sao chép");
      return;
    }
    setSaving(true);
    try {
      const cloned = await templateApi.cloneToBatch(cloneSourceId, {
        batchId: selectedScope.batchId,
        batchName: selectedScope.batchName,
        name: cloneCustomName.trim() || undefined,
      });
      toast.success(`Đã sao chép mẫu sang đợt ${selectedScope.batchId} kèm toàn bộ tiêu chí`);
      setShowCloneModal(false);
      await loadData(cloned.id);
      onDataChanged?.();
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể sao chép mẫu đánh giá"));
      }
    } finally {
      setSaving(false);
    }
  };

  const openEditTemplate = (tpl: EvaluationTemplate) => {
    setEditingTemplate(tpl);
    setTemplateForm({
      name: tpl.name,
      position: tpl.position ?? "",
      context: tpl.context === "INTERVIEW" ? "INTERVIEW" : "INTERNSHIP",
      description: tpl.description ?? "",
      active: tpl.active !== false,
    });
    setShowTemplateModal(true);
  };

  const handleSaveTemplate = async () => {
    const cleanName = templateForm.name.trim();
    if (!cleanName) {
      toast.error("Vui lòng nhập tên mẫu đánh giá");
      return;
    }
    setSaving(true);
    try {
      const resolvedBatchId =
        selectedScope?.kind === "BATCH" && templateForm.context !== "INTERVIEW"
          ? selectedScope.batchId
          : null;
      const resolvedBatchName =
        selectedScope?.kind === "BATCH" && templateForm.context !== "INTERVIEW"
          ? selectedScope.batchName
          : null;

      let savedId: string;
      if (editingTemplate) {
        const updated = await templateApi.update(editingTemplate.id, {
          name: cleanName,
          position: templateForm.position.trim() || undefined,
          context: templateForm.context,
          batchId: editingTemplate.batchId ?? resolvedBatchId,
          batchName: editingTemplate.batchName ?? resolvedBatchName,
          description: templateForm.description.trim() || undefined,
          active: templateForm.active,
        });
        savedId = updated.id;
        toast.success("Đã cập nhật mẫu đánh giá");
      } else {
        const created = await templateApi.create({
          name: cleanName,
          position: templateForm.position.trim() || undefined,
          context: templateForm.context,
          batchId: resolvedBatchId,
          batchName: resolvedBatchName,
          description: templateForm.description.trim() || undefined,
          active: templateForm.active,
        });
        savedId = created.id;
        toast.success("Đã tạo mẫu đánh giá mới. Hãy bổ sung tiêu chí để Mentor & HR có thể sử dụng.");
      }
      setShowTemplateModal(false);
      await loadData(savedId);
      onDataChanged?.();
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể lưu mẫu đánh giá"));
      }
    } finally {
      setSaving(false);
    }
  };

  const handleToggleActive = async (tpl: EvaluationTemplate) => {
    const nextActive = tpl.active === false;
    setSaving(true);
    try {
      await templateApi.toggleActive(tpl.id, nextActive);
      toast.success(nextActive ? "Đã kích hoạt mẫu đánh giá" : "Đã tạm tắt mẫu đánh giá");
      await loadData(tpl.id);
      onDataChanged?.();
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể đổi trạng thái mẫu đánh giá"));
      }
    } finally {
      setSaving(false);
    }
  };

  const handleDeleteTemplate = async (tpl: EvaluationTemplate) => {
    if (!canDeleteTemplate(tpl)) {
      toast.error("Staff chỉ được xóa mẫu do chính mình tạo; mẫu hệ thống chỉ Admin mới có thể xóa.");
      return;
    }
    const ok = await confirmAction({
      title: "Xóa mẫu đánh giá",
      message: `Bạn có chắc muốn xóa mẫu "${tpl.name}"? (Chỉ xóa được khi chưa có phiếu chấm nào)`,
      confirmLabel: "Xóa mẫu",
      variant: "danger",
    });
    if (!ok) {
      return;
    }
    setSaving(true);
    try {
      await templateApi.delete(tpl.id);
      toast.success("Đã xóa mẫu đánh giá");
      await loadData();
      onDataChanged?.();
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể xóa mẫu đánh giá"));
      }
    } finally {
      setSaving(false);
    }
  };

  const openAddCriteria = () => {
    if (!selectedTemplate) return;
    const firstSkill = availableSkillsForAdd[0];
    setEditingCriteria(null);
    setCriteriaForm({
      skillId: firstSkill?.id ?? "",
      category: EVALUATION_CATEGORY_ORDER[0],
      description: "",
      weight: "20",
      minScore: "0",
      required: true,
    });
    setShowCriteriaModal(true);
  };

  const openEditCriteria = (criteria: EvaluationCriteria) => {
    setEditingCriteria(criteria);
    setCriteriaForm({
      skillId: criteria.skillId,
      category: criteria.category || EVALUATION_CATEGORY_ORDER[0],
      description: criteria.description ?? "",
      weight: String(criteria.weight ?? 20),
      minScore: String(criteria.minScore ?? 0),
      required: criteria.required !== false,
    });
    setShowCriteriaModal(true);
  };

  const handleSaveCriteria = async () => {
    if (!selectedTemplate) return;
    const weight = Number(criteriaForm.weight);
    const minScore = Number(criteriaForm.minScore);
    if (!Number.isFinite(weight) || weight <= 0 || weight > 100) {
      toast.error("Trọng số phải lớn hơn 0 và không vượt quá 100");
      return;
    }
    if (!Number.isFinite(minScore) || minScore < 0 || minScore > 100) {
      toast.error("Điểm tối thiểu phải nằm trong khoảng 0-100");
      return;
    }
    if (!editingCriteria && !criteriaForm.skillId) {
      toast.error("Vui lòng chọn kỹ năng từ danh mục chuẩn");
      return;
    }

    setSaving(true);
    try {
      if (editingCriteria) {
        await templateApi.updateCriteria(selectedTemplate.id, editingCriteria.id, {
          category: criteriaForm.category,
          description: criteriaForm.description.trim(),
          weight,
          minScore,
          required: criteriaForm.required,
        });
        toast.success("Đã cập nhật tiêu chí");
      } else {
        await templateApi.addCriteria(selectedTemplate.id, {
          skillId: criteriaForm.skillId,
          category: criteriaForm.category,
          description: criteriaForm.description.trim() || undefined,
          weight,
          minScore,
          required: criteriaForm.required,
        });
        toast.success("Đã thêm tiêu chí vào mẫu đánh giá");
      }
      setShowCriteriaModal(false);
      await loadData(selectedTemplate.id);
      onDataChanged?.();
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể lưu tiêu chí"));
      }
    } finally {
      setSaving(false);
    }
  };

  const handleDeleteCriteria = async (criteria: EvaluationCriteria) => {
    if (!selectedTemplate) return;
    const ok = await confirmAction({
      title: "Xóa tiêu chí đánh giá",
      message: `Xóa tiêu chí "${criteria.skillName}" khỏi mẫu "${selectedTemplate.name}"?`,
      confirmLabel: "Xóa tiêu chí",
      variant: "danger",
    });
    if (!ok) {
      return;
    }
    setSaving(true);
    try {
      await templateApi.deleteCriteria(selectedTemplate.id, criteria.id);
      toast.success("Đã xóa tiêu chí");
      await loadData(selectedTemplate.id);
      onDataChanged?.();
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể xóa tiêu chí"));
      }
    } finally {
      setSaving(false);
    }
  };

  const readyCount = scopedTemplates.filter((t) => t.active !== false && (t.criteria?.length ?? 0) > 0).length;
  const emptyCount = scopedTemplates.filter((t) => (t.criteria?.length ?? 0) === 0).length;
  const inactiveCount = scopedTemplates.filter((t) => t.active === false).length;

  return (
    <div className="space-y-5">
      {/* Bước 1: Khung chọn Đợt thực tập IOC */}
      <Card className="border-border">
        <CardHeader className="pb-3 border-b border-border/70">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <span className="inline-flex h-6 w-6 items-center justify-center rounded-full bg-primary text-white text-xs font-bold">
                  1
                </span>
                <CardTitle className="text-base">
                  Chọn Đợt thực tập IOC trước khi quản lý mẫu đánh giá
                </CardTitle>
                <Badge variant={isAdmin ? "primary" : "self"} size="sm">
                  {isAdmin ? "Admin — Toàn quyền" : "Staff — Vận hành đào tạo"}
                </Badge>
              </div>
              <CardDescription>
                Mỗi Đợt thực tập IOC sở hữu khung mẫu đánh giá riêng để Mentor chấm điểm và HR chọn sẵn khi khởi tạo JD nội bộ.
              </CardDescription>
            </div>
            <Button variant="outline" size="sm" onClick={() => void loadData()} disabled={loading}>
              <RefreshCw className={`h-3.5 w-3.5 mr-1.5 ${loading ? "animate-spin" : ""}`} />
              Làm mới
            </Button>
          </div>
        </CardHeader>

        <CardContent className="pt-4 space-y-4">
          {loading && batches.length === 0 ? (
            <div className="py-8 flex items-center justify-center gap-2 text-sm text-muted">
              <Loader2 className="h-4 w-4 animate-spin text-primary" />
              Đang tải danh sách đợt thực tập IOC...
            </div>
          ) : (
            <>
              {/* Thanh phân trang theo Quý */}
              {quarterPages.length > 0 && (
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 pb-3 border-b border-border/70">
                  <div className="flex flex-wrap items-center gap-1.5">
                    {quarterPages.map((q) => {
                      const isCurrent = activeQuarterKey === q.meta.key;
                      return (
                        <button
                          key={q.meta.key}
                          type="button"
                          onClick={() => setSelectedQuarterKey(q.meta.key)}
                          className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold border transition-all cursor-pointer ${
                            isCurrent
                              ? "border-primary bg-primary text-white shadow-2xs"
                              : "border-border bg-surface text-foreground hover:border-primary/40 hover:bg-slate-50"
                          }`}
                        >
                          <CalendarDays className="h-3.5 w-3.5" />
                          <span>{q.meta.label}</span>
                          <span
                            className={`px-1.5 py-0.2 rounded-full text-[11px] font-bold ${
                              isCurrent ? "bg-white/20 text-white" : "bg-slate-100 text-slate-600"
                            }`}
                          >
                            {q.batches.length}
                          </span>
                        </button>
                      );
                    })}
                    {quarterPages.length > 1 && (
                      <button
                        type="button"
                        onClick={() => setSelectedQuarterKey("ALL")}
                        className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold border transition-all cursor-pointer ${
                          activeQuarterKey === "ALL"
                            ? "border-slate-800 bg-slate-800 text-white"
                            : "border-border bg-surface text-muted hover:text-foreground hover:bg-slate-50"
                        }`}
                      >
                        Tất cả ({batches.length})
                      </button>
                    )}
                  </div>

                  {/* Điều hướng Quý trước / Quý sau */}
                  {quarterPages.length > 1 && activeQuarterKey !== "ALL" && activeQuarterIndex >= 0 && (
                    <div className="flex items-center gap-1.5 shrink-0 self-end sm:self-auto">
                      <span className="text-[11px] text-muted mr-1">
                        Trang {activeQuarterIndex + 1}/{quarterPages.length}
                        {quarterPages[activeQuarterIndex]?.meta.rangeHint
                          ? ` • ${quarterPages[activeQuarterIndex].meta.rangeHint}`
                          : ""}
                      </span>
                      <button
                        type="button"
                        title="Quý mới hơn"
                        disabled={activeQuarterIndex <= 0}
                        onClick={() =>
                          setSelectedQuarterKey(quarterPages[activeQuarterIndex - 1].meta.key)
                        }
                        className="inline-flex items-center gap-0.5 px-2 py-1 rounded-lg border border-border bg-surface text-xs font-medium text-foreground hover:bg-slate-50 disabled:opacity-40 disabled:cursor-not-allowed cursor-pointer"
                      >
                        <ChevronLeft className="h-3.5 w-3.5" />
                        Sau
                      </button>
                      <button
                        type="button"
                        title="Quý cũ hơn"
                        disabled={activeQuarterIndex >= quarterPages.length - 1}
                        onClick={() =>
                          setSelectedQuarterKey(quarterPages[activeQuarterIndex + 1].meta.key)
                        }
                        className="inline-flex items-center gap-0.5 px-2 py-1 rounded-lg border border-border bg-surface text-xs font-medium text-foreground hover:bg-slate-50 disabled:opacity-40 disabled:cursor-not-allowed cursor-pointer"
                      >
                        Trước
                        <ChevronRight className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  )}
                </div>
              )}

              {/* Danh sách Đợt thực tập IOC thuộc Quý đang chọn */}
              {visibleBatches.length === 0 ? (
                <div className="py-6 text-center text-xs text-muted border border-dashed border-border rounded-xl">
                  Chưa có đợt thực tập IOC nào trong quý này.
                </div>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
                  {visibleBatches.map((b) => {
                    const code = b.batchId || b.batchCode || "";
                    const count = templateCountByBatch.map.get(code.trim().toLowerCase()) ?? 0;
                    const isSelected =
                      selectedScope?.kind === "BATCH" &&
                      selectedScope.batchId.toLowerCase() === code.trim().toLowerCase();
                    const statusLabel =
                      b.status === "CLOSED"
                        ? "Đã đóng"
                        : b.status === "IN_PROGRESS"
                          ? "Đang diễn ra"
                          : "Đang mở";
                    return (
                      <button
                        key={b.recordId || code}
                        type="button"
                        onClick={() => {
                          setSelectedScope({
                            kind: "BATCH",
                            batchId: code,
                            batchName: b.name || code,
                            startDate: b.startDate,
                            endDate: b.endDate,
                            durationWeeks: b.durationWeeks,
                          });
                          setSelectedId(null);
                          setSearch("");
                          setStatusFilter("ALL");
                        }}
                        className={`text-left rounded-xl border p-4 transition-all cursor-pointer space-y-2.5 ${
                          isSelected
                            ? "border-primary bg-primary/5 ring-2 ring-primary/15 shadow-xs"
                            : "border-border bg-surface hover:border-primary/40 hover:bg-slate-50/70"
                        }`}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <div className="min-w-0">
                            <div className="flex items-center gap-1.5">
                              <Layers className="h-4 w-4 text-primary shrink-0" />
                              <span className="text-xs font-mono font-bold text-primary truncate">
                                {code}
                              </span>
                            </div>
                            <p className="text-sm font-semibold text-foreground mt-1 line-clamp-1">
                              {b.name || code}
                            </p>
                          </div>
                          <Badge
                            variant={b.status === "CLOSED" ? "outline" : "verified"}
                            size="sm"
                          >
                            {statusLabel}
                          </Badge>
                        </div>

                        <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted pt-1 border-t border-border/60">
                          <span className="inline-flex items-center gap-1">
                            <CalendarDays className="h-3.5 w-3.5" />
                            {b.startDate && b.endDate
                              ? `${formatShortDate(b.startDate)} → ${formatShortDate(b.endDate)}`
                              : "Chưa cấu hình ngày"}
                            {b.durationWeeks ? ` (${b.durationWeeks} tuần)` : ""}
                          </span>
                          <span className="font-semibold text-foreground whitespace-nowrap">
                            {count} mẫu phiếu
                          </span>
                        </div>
                      </button>
                    );
                  })}
                </div>
              )}

              {/* Thẻ tách biệt cho Mẫu chuẩn chung & Phỏng vấn */}
              <div className="pt-2 border-t border-border/60">
                <button
                  type="button"
                  onClick={() => {
                    setSelectedScope({ kind: "GLOBAL" });
                    setSelectedId(null);
                    setSearch("");
                    setContextFilter("ALL");
                    setStatusFilter("ALL");
                  }}
                  className={`w-full text-left rounded-xl border p-3.5 transition-all cursor-pointer flex flex-col sm:flex-row sm:items-center justify-between gap-3 ${
                    selectedScope?.kind === "GLOBAL"
                      ? "border-indigo-600 bg-indigo-50/60 ring-2 ring-indigo-500/20 shadow-xs"
                      : "border-dashed border-slate-300 bg-slate-50/60 hover:border-indigo-400 hover:bg-indigo-50/30"
                  }`}
                >
                  <div className="flex items-start sm:items-center gap-3 min-w-0">
                    <div className="h-9 w-9 rounded-lg bg-indigo-100 text-indigo-700 flex items-center justify-center shrink-0">
                      <Globe className="h-4 w-4" />
                    </div>
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <p className="text-sm font-semibold text-foreground">
                          Mẫu chuẩn chung &amp; Phỏng vấn
                        </p>
                        <Badge variant="self" size="sm">
                          Hệ thống / Dùng chung
                        </Badge>
                      </div>
                      <p className="text-xs text-muted mt-0.5">
                        Khung mẫu chuẩn dùng chung đa đợt (để sao chép nhanh sang các quý mới) và các mẫu đánh giá Phỏng vấn kỹ thuật.
                      </p>
                    </div>
                  </div>
                  <span className="text-xs font-semibold text-indigo-700 whitespace-nowrap shrink-0">
                    {templateCountByBatch.globalCount} mẫu phiếu →
                  </span>
                </button>
              </div>
            </>
          )}
        </CardContent>
      </Card>

      {/* Bước 2: Chỉ mở sau khi đã chọn Đợt thực tập hoặc Mẫu chuẩn chung */}
      {!selectedScope ? (
        <Card className="border-dashed border-2 border-slate-300 bg-slate-50/40">
          <CardContent className="py-14 text-center space-y-2.5">
            <FolderKanban className="h-10 w-10 text-slate-400 mx-auto" />
            <p className="text-base font-semibold text-foreground">
              Hãy chọn một Đợt thực tập IOC ở Bước 1 để bắt đầu
            </p>
            <p className="text-sm text-muted max-w-lg mx-auto">
              Sau khi chọn đợt thực tập, khu vực quản lý mẫu đánh giá năng lực, sao chép từ mẫu chuẩn và cấu hình tiêu chí chấm điểm của đợt đó sẽ hiển thị tại đây.
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {/* Header Bước 2 */}
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 bg-surface border border-border rounded-xl p-4">
            <div className="space-y-1 min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <span className="inline-flex h-6 w-6 items-center justify-center rounded-full bg-primary text-white text-xs font-bold">
                  2
                </span>
                <h2 className="text-base font-semibold text-foreground">
                  {selectedScope.kind === "BATCH"
                    ? `Quản lý phiếu đánh giá — ${selectedScope.batchName}`
                    : "Quản lý mẫu chuẩn chung & Phỏng vấn"}
                </h2>
                {selectedScope.kind === "BATCH" && (
                  <Badge variant="primary" size="sm">
                    {selectedScope.batchId}
                    {selectedScope.durationWeeks ? ` • ${selectedScope.durationWeeks} tuần` : ""}
                  </Badge>
                )}
              </div>
              <p className="text-xs text-muted">
                {selectedScope.kind === "BATCH"
                  ? "Các mẫu tạo tại đây sẽ gắn trực tiếp vào đợt thực tập này để HR chọn sẵn khi tạo JD nội bộ và Mentor sử dụng khi đánh giá."
                  : "Các mẫu hệ thống dùng chung cho nhiều đợt thực tập và các mẫu đánh giá buổi phỏng vấn kỹ thuật."}
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2 shrink-0">
              {selectedScope.kind === "BATCH" && globalTemplatesForClone.length > 0 && (
                <Button variant="outline" size="sm" onClick={openCloneFromGlobalModal} disabled={saving}>
                  <Copy className="h-3.5 w-3.5 mr-1.5" />
                  Sao chép từ mẫu chuẩn
                </Button>
              )}
              <Button variant="primary" size="sm" onClick={openCreateTemplate}>
                <Plus className="h-3.5 w-3.5 mr-1.5" />
                {selectedScope.kind === "BATCH" ? "Tạo mẫu cho đợt này" : "Tạo mẫu đánh giá"}
              </Button>
            </div>
          </div>

          {/* Filters */}
          <div className="flex flex-col lg:flex-row gap-3 items-stretch lg:items-center justify-between">
            <div className="relative flex-1 max-w-md">
              <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Tìm theo tên mẫu, vị trí áp dụng..."
                className="w-full pl-9 pr-3 py-2 text-sm rounded-lg border border-border bg-surface text-foreground outline-none focus:border-primary"
              />
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {selectedScope.kind === "GLOBAL" && (
                <select
                  aria-label="Lọc theo bối cảnh"
                  value={contextFilter}
                  onChange={(e) => setContextFilter(e.target.value as ContextFilter)}
                  className="rounded-lg border border-border bg-surface px-3 py-2 text-xs font-medium text-foreground outline-none focus:border-primary"
                >
                  <option value="ALL">Tất cả bối cảnh</option>
                  <option value="INTERNSHIP">Thực tập IOC</option>
                  <option value="INTERVIEW">Phỏng vấn</option>
                </select>
              )}

              <div className="inline-flex flex-wrap gap-1.5">
                {(
                  [
                    { id: "ALL", label: `Tất cả (${scopedTemplates.length})` },
                    { id: "READY", label: `Sẵn sàng (${readyCount})` },
                    { id: "EMPTY", label: `Chưa có tiêu chí (${emptyCount})` },
                    { id: "INACTIVE", label: `Đang tắt (${inactiveCount})` },
                  ] as const
                ).map((pill) => (
                  <button
                    key={pill.id}
                    type="button"
                    onClick={() => setStatusFilter(pill.id)}
                    className={`px-2.5 py-1.5 rounded-full text-xs font-medium border transition-colors whitespace-nowrap ${
                      statusFilter === pill.id
                        ? "border-primary bg-primary/10 text-primary"
                        : "border-border bg-surface text-muted hover:text-foreground"
                    }`}
                  >
                    {pill.label}
                  </button>
                ))}
              </div>
            </div>
          </div>

      {/* Main Split Content */}
      {loading ? (
        <Card>
          <CardContent className="py-12 flex items-center justify-center gap-2 text-sm text-muted">
            <Loader2 className="h-4 w-4 animate-spin text-primary" />
            Đang tải danh sách mẫu đánh giá...
          </CardContent>
        </Card>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
          {/* Left: Template List */}
          <div className="lg:col-span-5 space-y-2.5">
            {filteredTemplates.length === 0 ? (
              <Card>
                <CardContent className="py-10 text-center space-y-3 text-sm text-muted">
                  <p>
                    {selectedScope.kind === "BATCH"
                      ? `Đợt ${selectedScope.batchId} chưa có mẫu đánh giá nào phù hợp.`
                      : "Không tìm thấy mẫu đánh giá phù hợp bộ lọc."}
                  </p>
                  {selectedScope.kind === "BATCH" && (
                    <div className="flex flex-wrap items-center justify-center gap-2">
                      {globalTemplatesForClone.length > 0 && (
                        <Button variant="outline" size="sm" onClick={openCloneFromGlobalModal}>
                          <Copy className="h-3.5 w-3.5 mr-1.5" />
                          Sao chép từ mẫu chuẩn
                        </Button>
                      )}
                      <Button variant="primary" size="sm" onClick={openCreateTemplate}>
                        <Plus className="h-3.5 w-3.5 mr-1.5" />
                        Tạo mẫu mới
                      </Button>
                    </div>
                  )}
                </CardContent>
              </Card>
            ) : (
              filteredTemplates.map((tpl) => {
                const isSelected = selectedTemplate?.id === tpl.id;
                const criteriaCount = tpl.criteria?.length ?? 0;
                const isActive = tpl.active !== false;
                const isSystemTemplate = !tpl.createdBy;
                const weightSum =
                  Math.round((tpl.criteria ?? []).reduce((s, c) => s + Number(c.weight || 0), 0) * 100) / 100;

                return (
                  <div
                    key={tpl.id}
                    onClick={() => setSelectedId(tpl.id)}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(e) => {
                      if (e.key === "Enter" || e.key === " ") {
                        e.preventDefault();
                        setSelectedId(tpl.id);
                      }
                    }}
                    className={`rounded-xl border p-3.5 transition-all cursor-pointer space-y-2 ${
                      isSelected
                        ? "border-primary bg-primary/5 shadow-xs"
                        : "border-border bg-surface hover:border-primary/40"
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-semibold text-foreground truncate" title={tpl.name}>
                          {tpl.name}
                        </p>
                        <p
                          className="text-xs text-muted truncate mt-0.5"
                          title={tpl.position || tpl.description || ""}
                        >
                          {tpl.position ? `Vị trí: ${tpl.position}` : tpl.description || "Áp dụng chung"}
                        </p>
                      </div>

                      <div className="flex items-center gap-1 shrink-0" onClick={(e) => e.stopPropagation()}>
                        <button
                          type="button"
                          title="Chỉnh sửa mẫu"
                          onClick={() => openEditTemplate(tpl)}
                          className="p-1.5 rounded-md text-muted hover:text-foreground hover:bg-background transition-colors"
                        >
                          <Edit3 className="h-3.5 w-3.5" />
                        </button>
                        <button
                          type="button"
                          title={isActive ? "Tạm tắt mẫu" : "Kích hoạt mẫu"}
                          disabled={saving}
                          onClick={() => void handleToggleActive(tpl)}
                          className={`p-1.5 rounded-md transition-colors ${
                            isActive
                              ? "text-emerald-600 hover:bg-emerald-50"
                              : "text-muted hover:text-primary hover:bg-background"
                          }`}
                        >
                          <Power className="h-3.5 w-3.5" />
                        </button>
                        {canDeleteTemplate(tpl) ? (
                          <button
                            type="button"
                            title="Xóa mẫu"
                            disabled={saving}
                            onClick={() => void handleDeleteTemplate(tpl)}
                            className="p-1.5 rounded-md text-muted hover:text-rose-600 hover:bg-rose-50 transition-colors"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        ) : (
                          <span
                            title="Mẫu hệ thống / Admin — Staff không thể xóa cứng"
                            className="p-1.5 rounded-md text-muted/50 cursor-not-allowed"
                          >
                            <Lock className="h-3.5 w-3.5" />
                          </span>
                        )}
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                      <Badge variant="outline" size="sm">
                        {tpl.context === "INTERVIEW" ? "Phỏng vấn" : "Thực tập IOC"}
                      </Badge>
                      {!isActive ? (
                        <Badge variant="outline" size="sm" className="text-muted">
                          Đang tắt
                        </Badge>
                      ) : criteriaCount === 0 ? (
                        <Badge variant="warning" size="sm">
                          Chưa có tiêu chí
                        </Badge>
                      ) : (
                        <Badge variant="verified" size="sm">
                          Sẵn sàng
                        </Badge>
                      )}
                      {isSystemTemplate && (
                        <Badge variant="self" size="sm">
                          Hệ thống
                        </Badge>
                      )}
                      <span className="ml-auto text-muted whitespace-nowrap">
                        {criteriaCount} tiêu chí • {weightSum}%
                      </span>
                    </div>
                  </div>
                );
              })
            )}
          </div>

          {/* Right: Criteria Management Detail */}
          <div className="lg:col-span-7">
            {!selectedTemplate ? (
              <Card>
                <CardContent className="py-12 text-center text-sm text-muted">
                  Chọn một mẫu đánh giá bên trái hoặc tạo mẫu mới để cấu hình tiêu chí.
                </CardContent>
              </Card>
            ) : (
              <Card>
                <CardHeader className="border-b border-border pb-4">
                  <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                    <div className="min-w-0 space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <FileText className="h-4 w-4 text-primary shrink-0" />
                        <CardTitle className="text-base truncate" title={selectedTemplate.name}>
                          {selectedTemplate.name}
                        </CardTitle>
                      </div>
                      <CardDescription>
                        {selectedTemplate.description || "Chưa có mô tả cho mẫu khung đánh giá này."}
                      </CardDescription>
                      <div className="flex flex-wrap items-center gap-2 pt-1 text-xs text-muted">
                        <span>
                          Bối cảnh:{" "}
                          <strong className="text-foreground">
                            {selectedTemplate.context === "INTERVIEW" ? "Phỏng vấn" : "Thực tập IOC"}
                          </strong>
                        </span>
                        {selectedTemplate.position && (
                          <>
                            <span>•</span>
                            <span>
                              Vị trí: <strong className="text-foreground">{selectedTemplate.position}</strong>
                            </span>
                          </>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center gap-2 shrink-0">
                      <Button variant="outline" size="sm" onClick={() => openEditTemplate(selectedTemplate)}>
                        <Edit3 className="h-3.5 w-3.5 mr-1" />
                        Sửa mẫu
                      </Button>
                      <Button
                        variant="primary"
                        size="sm"
                        onClick={openAddCriteria}
                        disabled={availableSkillsForAdd.length === 0}
                      >
                        <Plus className="h-3.5 w-3.5 mr-1" />
                        Thêm tiêu chí
                      </Button>
                    </div>
                  </div>

                  {/* Weight & Readiness Banner */}
                  <div className="mt-3 pt-3 border-t border-border/70 flex flex-wrap items-center justify-between gap-2 text-xs">
                    <div className="flex items-center gap-2">
                      {(selectedTemplate.criteria?.length ?? 0) === 0 ? (
                        <span className="inline-flex items-center gap-1.5 text-amber-700 font-medium">
                          <AlertTriangle className="h-3.5 w-3.5" />
                          Mẫu chưa có tiêu chí — Mentor sẽ chưa thấy mẫu này khi chấm điểm
                        </span>
                      ) : selectedTemplate.active === false ? (
                        <span className="inline-flex items-center gap-1.5 text-muted font-medium">
                          <Power className="h-3.5 w-3.5" />
                          Mẫu đang tạm tắt — không hiển thị với Mentor
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1.5 text-emerald-700 font-medium">
                          <CheckCircle2 className="h-3.5 w-3.5" />
                          Đang hiển thị cho Mentor chấm điểm
                        </span>
                      )}
                    </div>
                    <span
                      className={`font-semibold whitespace-nowrap ${
                        totalWeight === 100
                          ? "text-emerald-700"
                          : totalWeight > 0
                            ? "text-amber-700"
                            : "text-muted"
                      }`}
                    >
                      Tổng trọng số: {totalWeight}% {totalWeight !== 100 && totalWeight > 0 ? "(khuyến nghị 100%)" : ""}
                    </span>
                  </div>
                </CardHeader>

                <CardContent className="pt-4 space-y-5">
                  {(selectedTemplate.criteria?.length ?? 0) === 0 ? (
                    <div className="py-10 text-center space-y-3 border border-dashed border-border rounded-xl bg-background/50">
                      <p className="text-sm text-muted">
                        Chưa có tiêu chí nào trong mẫu đánh giá này.
                      </p>
                      <Button variant="primary" size="sm" onClick={openAddCriteria}>
                        <Plus className="h-3.5 w-3.5 mr-1.5" />
                        Thêm tiêu chí đầu tiên
                      </Button>
                    </div>
                  ) : (
                    groupedCriteria.map((group) => (
                      <div key={group.category} className="space-y-2">
                        <div className="flex items-center justify-between px-1">
                          <h3 className="text-xs font-semibold uppercase tracking-wide text-muted">
                            {group.category}
                          </h3>
                          <span className="text-xs text-muted">{group.items.length} tiêu chí</span>
                        </div>

                        <div className="divide-y divide-border rounded-xl border border-border overflow-hidden bg-background">
                          {group.items.map((criteria) => (
                            <div
                              key={criteria.id}
                              className="p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2.5"
                            >
                              <div className="min-w-0 space-y-0.5">
                                <div className="flex flex-wrap items-center gap-2">
                                  <span className="text-sm font-semibold text-foreground">
                                    {criteria.skillName}
                                  </span>
                                  <Badge variant="outline" size="sm">
                                    {criteria.skillCode}
                                  </Badge>
                                  {criteria.required !== false && (
                                    <Badge variant="primary" size="sm">
                                      Bắt buộc
                                    </Badge>
                                  )}
                                </div>
                                {criteria.description && (
                                  <p className="text-xs text-muted">{criteria.description}</p>
                                )}
                              </div>

                              <div className="flex items-center gap-3 shrink-0">
                                <div className="text-right text-xs whitespace-nowrap">
                                  <span className="font-semibold text-primary">{criteria.weight}%</span>
                                  <span className="text-muted ml-2">Tối thiểu: {criteria.minScore}đ</span>
                                </div>
                                <div className="flex items-center gap-1">
                                  <button
                                    type="button"
                                    title="Sửa tiêu chí"
                                    onClick={() => openEditCriteria(criteria)}
                                    className="p-1.5 rounded-md text-muted hover:text-foreground hover:bg-surface transition-colors"
                                  >
                                    <Edit3 className="h-3.5 w-3.5" />
                                  </button>
                                  <button
                                    type="button"
                                    title="Xóa tiêu chí"
                                    disabled={saving}
                                    onClick={() => void handleDeleteCriteria(criteria)}
                                    className="p-1.5 rounded-md text-muted hover:text-rose-600 hover:bg-rose-50 transition-colors"
                                  >
                                    <Trash2 className="h-3.5 w-3.5" />
                                  </button>
                                </div>
                              </div>
                            </div>
                          ))}
                        </div>
                      </div>
                    ))
                  )}
                </CardContent>
              </Card>
            )}
          </div>
        </div>
      )}
        </div>
      )}

      {/* Clone Standard Template into Selected Batch Modal */}
      <Modal
        isOpen={showCloneModal}
        onClose={() => setShowCloneModal(false)}
        title={
          selectedScope?.kind === "BATCH"
            ? `Sao chép mẫu chuẩn sang đợt ${selectedScope.batchId}`
            : "Sao chép mẫu chuẩn"
        }
      >
        <div className="space-y-4">
          <p className="text-xs text-muted">
            Toàn bộ kỹ năng, trọng số và điểm tối thiểu của mẫu chuẩn sẽ được nhân bản sang đợt thực tập này để bạn tùy chỉnh riêng mà không ảnh hưởng tới mẫu gốc.
          </p>
          <div className="space-y-1">
            <label className="text-sm font-medium text-foreground block">Chọn mẫu chuẩn gốc *</label>
            <select
              value={cloneSourceId}
              onChange={(e) => {
                const nextId = e.target.value;
                setCloneSourceId(nextId);
                const found = globalTemplatesForClone.find((t) => t.id === nextId);
                if (found && selectedScope?.kind === "BATCH") {
                  setCloneCustomName(`${found.name} (${selectedScope.batchId})`);
                }
              }}
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
            >
              <option value="">-- Chọn mẫu chuẩn --</option>
              {globalTemplatesForClone.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name} ({t.criteria?.length ?? 0} tiêu chí)
                </option>
              ))}
            </select>
          </div>
          <Input
            label="Tên mẫu mới cho đợt này"
            placeholder="VD: Java Backend – Thực tập (IOC-2026-B1)"
            value={cloneCustomName}
            onChange={(e) => setCloneCustomName(e.target.value)}
          />
          <div className="flex justify-end gap-2 pt-2 border-t border-border">
            <Button variant="outline" onClick={() => setShowCloneModal(false)}>
              Hủy
            </Button>
            <Button variant="primary" onClick={() => void handleCloneToBatch()} disabled={saving || !cloneSourceId}>
              {saving ? "Đang sao chép..." : "Sao chép vào đợt này"}
            </Button>
          </div>
        </div>
      </Modal>

      {/* Create / Edit Template Modal */}
      <Modal
        isOpen={showTemplateModal}
        onClose={() => setShowTemplateModal(false)}
        title={editingTemplate ? "Chỉnh sửa mẫu đánh giá" : "Tạo mẫu đánh giá mới"}
      >
        <div className="space-y-4">
          {selectedScope?.kind === "BATCH" && (
            <div className="rounded-lg border border-indigo-200 bg-indigo-50/70 px-3 py-2 text-xs text-indigo-900 flex items-center gap-2">
              <Layers className="h-4 w-4 text-indigo-600 shrink-0" />
              <span>
                Đợt thực tập áp dụng:{" "}
                <strong>
                  {selectedScope.batchId} • {selectedScope.batchName}
                </strong>
              </span>
            </div>
          )}

          <Input
            label="Tên mẫu đánh giá *"
            placeholder="VD: Java Backend – Thực tập IOC"
            value={templateForm.name}
            onChange={(e) => setTemplateForm((f) => ({ ...f, name: e.target.value }))}
          />

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div className="space-y-1">
              <label className="text-sm font-medium text-foreground block">Bối cảnh áp dụng</label>
              <select
                disabled={selectedScope?.kind === "BATCH"}
                value={selectedScope?.kind === "BATCH" ? "INTERNSHIP" : templateForm.context}
                onChange={(e) =>
                  setTemplateForm((f) => ({
                    ...f,
                    context: e.target.value === "INTERVIEW" ? "INTERVIEW" : "INTERNSHIP",
                  }))
                }
                className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary disabled:opacity-60"
              >
                <option value="INTERNSHIP">Thực tập IOC</option>
                {selectedScope?.kind !== "BATCH" && (
                  <option value="INTERVIEW">Phỏng vấn kỹ thuật</option>
                )}
              </select>
            </div>

            <Input
              label="Vị trí áp dụng (tùy chọn)"
              placeholder="VD: Java Backend, Frontend / Mobile..."
              value={templateForm.position}
              onChange={(e) => setTemplateForm((f) => ({ ...f, position: e.target.value }))}
            />
          </div>

          <div className="space-y-1">
            <label className="text-sm font-medium text-foreground block">Mô tả mẫu đánh giá</label>
            <textarea
              rows={3}
              placeholder="Mục đích sử dụng, đối tượng thực tập sinh / vòng phỏng vấn..."
              value={templateForm.description}
              onChange={(e) => setTemplateForm((f) => ({ ...f, description: e.target.value }))}
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
            />
          </div>

          <label className="flex items-center gap-2 text-sm text-foreground cursor-pointer select-none">
            <input
              type="checkbox"
              checked={templateForm.active}
              onChange={(e) => setTemplateForm((f) => ({ ...f, active: e.target.checked }))}
              className="rounded border-border accent-primary"
            />
            <span>Kích hoạt để Mentor sử dụng ngay (khi đã có ≥ 1 tiêu chí)</span>
          </label>

          <div className="flex justify-end gap-2 pt-2 border-t border-border">
            <Button variant="outline" onClick={() => setShowTemplateModal(false)}>
              Hủy
            </Button>
            <Button variant="primary" onClick={() => void handleSaveTemplate()} disabled={saving}>
              {saving ? "Đang lưu..." : editingTemplate ? "Lưu thay đổi" : "Tạo mẫu"}
            </Button>
          </div>
        </div>
      </Modal>

      {/* Add / Edit Criteria Modal */}
      <Modal
        isOpen={showCriteriaModal}
        onClose={() => setShowCriteriaModal(false)}
        title={editingCriteria ? `Chỉnh sửa tiêu chí: ${editingCriteria.skillName}` : "Thêm tiêu chí vào mẫu đánh giá"}
      >
        <div className="space-y-4">
          {!editingCriteria && (
            <div className="space-y-1">
              <label className="text-sm font-medium text-foreground block">Kỹ năng từ danh mục chuẩn *</label>
              <select
                value={criteriaForm.skillId}
                onChange={(e) => setCriteriaForm((f) => ({ ...f, skillId: e.target.value }))}
                className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
              >
                <option value="">-- Chọn kỹ năng --</option>
                {availableSkillsForAdd.map((sk) => (
                  <option key={sk.id} value={sk.id}>
                    {sk.name} ({sk.code} • {sk.group})
                  </option>
                ))}
              </select>
            </div>
          )}

          <div className="space-y-1">
            <label className="text-sm font-medium text-foreground block">Nhóm năng lực</label>
            <select
              value={criteriaForm.category}
              onChange={(e) => setCriteriaForm((f) => ({ ...f, category: e.target.value }))}
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
            >
              {EVALUATION_CATEGORY_ORDER.map((cat) => (
                <option key={cat} value={cat}>
                  {cat}
                </option>
              ))}
            </select>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <Input
              label="Trọng số (%) *"
              type="number"
              min={0.25}
              max={100}
              step={0.25}
              value={criteriaForm.weight}
              onChange={(e) => setCriteriaForm((f) => ({ ...f, weight: e.target.value }))}
            />
            <Input
              label="Điểm đạt tối thiểu (0-100)"
              type="number"
              min={0}
              max={100}
              value={criteriaForm.minScore}
              onChange={(e) => setCriteriaForm((f) => ({ ...f, minScore: e.target.value }))}
            />
          </div>

          <div className="space-y-1">
            <label className="text-sm font-medium text-foreground block">Mô tả tiêu chí đánh giá</label>
            <textarea
              rows={2}
              placeholder="Hướng dẫn chấm điểm cụ thể cho Mentor..."
              value={criteriaForm.description}
              onChange={(e) => setCriteriaForm((f) => ({ ...f, description: e.target.value }))}
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
            />
          </div>

          <label className="flex items-center gap-2 text-sm text-foreground cursor-pointer select-none">
            <input
              type="checkbox"
              checked={criteriaForm.required}
              onChange={(e) => setCriteriaForm((f) => ({ ...f, required: e.target.checked }))}
              className="rounded border-border accent-primary"
            />
            <span>Tiêu chí bắt buộc phải chấm điểm</span>
          </label>

          <div className="flex justify-end gap-2 pt-2 border-t border-border">
            <Button variant="outline" onClick={() => setShowCriteriaModal(false)}>
              Hủy
            </Button>
            <Button variant="primary" onClick={() => void handleSaveCriteria()} disabled={saving}>
              {saving ? "Đang lưu..." : editingCriteria ? "Lưu tiêu chí" : "Thêm tiêu chí"}
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
