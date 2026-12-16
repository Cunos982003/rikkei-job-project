import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  CheckCircle2,
  Edit3,
  FileText,
  Loader2,
  Lock,
  Plus,
  Power,
  RefreshCw,
  Search,
  Trash2,
} from "lucide-react";
import { toast } from "sonner";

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
import { EVALUATION_CATEGORY_ORDER, groupCriteriaByCategory } from "../profile/utils/evaluationUtils";
import { useAuthStore } from "../../store/useAuthStore";

interface EvaluationTemplateManagerProps {
  mode: "ADMIN" | "STAFF";
  onDataChanged?: () => void;
  refreshSignal?: number;
}

type StatusFilter = "ALL" | "READY" | "EMPTY" | "INACTIVE";
type ContextFilter = "ALL" | "INTERNSHIP" | "INTERVIEW";

function extractErrorMessage(err: unknown, fallback: string): string {
  const e = err as { response?: { data?: { message?: string } }; message?: string };
  return e?.response?.data?.message || e?.message || fallback;
}

export function EvaluationTemplateManager({ mode, onDataChanged, refreshSignal }: EvaluationTemplateManagerProps) {
  const currentUserId = useAuthStore((s) => s.user?.id ?? null);
  const isAdmin = mode === "ADMIN";
  const templateApi = isAdmin ? adminEvaluationTemplateApi : staffEvaluationTemplateApi;

  const [templates, setTemplates] = useState<EvaluationTemplate[]>([]);
  const [skills, setSkills] = useState<SkillCatalogOption[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [contextFilter, setContextFilter] = useState<ContextFilter>("ALL");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");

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
      const [tplList, skillList] = await Promise.all([
        templateApi.getAll(),
        evaluationApi.getSkillCatalog(),
      ]);
      setTemplates(tplList);
      setSkills(skillList);
      setSelectedId((prev) => {
        const target = preferredId ?? prev;
        if (target && tplList.some((t) => t.id === target)) {
          return target;
        }
        return tplList[0]?.id ?? null;
      });
    } catch (err) {
      toast.error(extractErrorMessage(err, "Không thể tải danh sách mẫu đánh giá"));
    } finally {
      setLoading(false);
    }
  }, [templateApi]);

  useEffect(() => {
    void loadData();
  }, [loadData, refreshSignal]);

  const filteredTemplates = useMemo(() => {
    const q = search.trim().toLowerCase();
    return templates.filter((t) => {
      const criteriaCount = t.criteria?.length ?? 0;
      const isActive = t.active !== false;
      if (contextFilter !== "ALL" && (t.context ?? "INTERNSHIP") !== contextFilter) {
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
  }, [templates, search, contextFilter, statusFilter]);

  const selectedTemplate = useMemo(
    () => templates.find((t) => t.id === selectedId) ?? filteredTemplates[0] ?? null,
    [templates, selectedId, filteredTemplates]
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
      let savedId: string;
      if (editingTemplate) {
        const updated = await templateApi.update(editingTemplate.id, {
          name: cleanName,
          position: templateForm.position.trim() || undefined,
          context: templateForm.context,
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
          description: templateForm.description.trim() || undefined,
          active: templateForm.active,
        });
        savedId = created.id;
        toast.success("Đã tạo mẫu đánh giá mới. Hãy bổ sung tiêu chí để Mentor có thể sử dụng.");
      }
      setShowTemplateModal(false);
      await loadData(savedId);
      onDataChanged?.();
    } catch (err) {
      toast.error(extractErrorMessage(err, "Không thể lưu mẫu đánh giá"));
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
      toast.error(extractErrorMessage(err, "Không thể đổi trạng thái mẫu đánh giá"));
    } finally {
      setSaving(false);
    }
  };

  const handleDeleteTemplate = async (tpl: EvaluationTemplate) => {
    if (!canDeleteTemplate(tpl)) {
      toast.error("Staff chỉ được xóa mẫu do chính mình tạo; mẫu hệ thống chỉ Admin mới có thể xóa.");
      return;
    }
    if (!window.confirm(`Bạn có chắc muốn xóa mẫu "${tpl.name}"? (Chỉ xóa được khi chưa có phiếu chấm nào)`)) {
      return;
    }
    setSaving(true);
    try {
      await templateApi.delete(tpl.id);
      toast.success("Đã xóa mẫu đánh giá");
      await loadData();
      onDataChanged?.();
    } catch (err) {
      toast.error(extractErrorMessage(err, "Không thể xóa mẫu đánh giá"));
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
      toast.error(extractErrorMessage(err, "Không thể lưu tiêu chí"));
    } finally {
      setSaving(false);
    }
  };

  const handleDeleteCriteria = async (criteria: EvaluationCriteria) => {
    if (!selectedTemplate) return;
    if (!window.confirm(`Xóa tiêu chí "${criteria.skillName}" khỏi mẫu "${selectedTemplate.name}"?`)) {
      return;
    }
    setSaving(true);
    try {
      await templateApi.deleteCriteria(selectedTemplate.id, criteria.id);
      toast.success("Đã xóa tiêu chí");
      await loadData(selectedTemplate.id);
      onDataChanged?.();
    } catch (err) {
      toast.error(extractErrorMessage(err, "Không thể xóa tiêu chí"));
    } finally {
      setSaving(false);
    }
  };

  const readyCount = templates.filter((t) => t.active !== false && (t.criteria?.length ?? 0) > 0).length;
  const emptyCount = templates.filter((t) => (t.criteria?.length ?? 0) === 0).length;
  const inactiveCount = templates.filter((t) => t.active === false).length;

  return (
    <div className="space-y-4">
      {/* Header & Role Policy Summary */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 bg-surface border border-border rounded-xl p-4">
        <div className="space-y-1 min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="text-base font-semibold text-foreground">
              Quản lý mẫu khung đánh giá năng lực
            </h2>
            <Badge variant={isAdmin ? "primary" : "self"} size="sm">
              {isAdmin ? "Admin — Toàn quyền" : "Staff — Vận hành đào tạo"}
            </Badge>
          </div>
          <p className="text-xs text-muted">
            {isAdmin
              ? "Tạo, sửa, bật/tắt và cấu hình tiêu chí theo 4 nhóm năng lực. Mentor chỉ sử dụng các mẫu đang hoạt động và đã có ít nhất 1 tiêu chí."
              : "Staff có thể tạo mẫu mới, chỉnh sửa, bật/tắt và cấu hình tiêu chí theo danh mục kỹ năng chuẩn. Mẫu hệ thống chuẩn được bảo vệ không cho xóa cứng."}
          </p>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <Button variant="outline" size="sm" onClick={() => void loadData()} disabled={loading}>
            <RefreshCw className={`h-3.5 w-3.5 mr-1.5 ${loading ? "animate-spin" : ""}`} />
            Làm mới
          </Button>
          <Button variant="primary" size="sm" onClick={openCreateTemplate}>
            <Plus className="h-3.5 w-3.5 mr-1.5" />
            Tạo mẫu đánh giá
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

          <div className="inline-flex flex-wrap gap-1.5">
            {(
              [
                { id: "ALL", label: `Tất cả (${templates.length})` },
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
                <CardContent className="py-10 text-center text-sm text-muted">
                  Không tìm thấy mẫu đánh giá phù hợp bộ lọc.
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

      {/* Create / Edit Template Modal */}
      <Modal
        isOpen={showTemplateModal}
        onClose={() => setShowTemplateModal(false)}
        title={editingTemplate ? "Chỉnh sửa mẫu đánh giá" : "Tạo mẫu đánh giá mới"}
      >
        <div className="space-y-4">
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
                value={templateForm.context}
                onChange={(e) =>
                  setTemplateForm((f) => ({
                    ...f,
                    context: e.target.value === "INTERVIEW" ? "INTERVIEW" : "INTERNSHIP",
                  }))
                }
                className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
              >
                <option value="INTERNSHIP">Thực tập IOC</option>
                <option value="INTERVIEW">Phỏng vấn kỹ thuật</option>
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
