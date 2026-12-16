import {
    useCallback,
    useEffect,
    useState,
} from "react";
import { useSearchParams } from "react-router-dom";

import {
    Award,
    RefreshCw,
    Search,
    Settings,
    AlertCircle,
    Edit3,
    Trash2,
    Plus,
    FileText,
    Scale,
    History,
    Loader2,
} from "lucide-react";

import { toast } from "sonner";

import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Modal } from "../../components/common/Modal";
import { Card, CardHeader, CardTitle, CardDescription, CardContent } from "../../components/common/Card";
import { Badge } from "../../components/common/Badge";

import {
    adminSkillApi,
    adminScoreWeightApi,
    adminChangeLogApi,
    type AdminSkill,
    type ScoreWeight,
    type ChangeLog,
    type ChangeLogsResponse,
    type WeightUpdateRequest,
} from "../../api/endpoints/admin-management.api";
import { EvaluationTemplateManager } from "../../features/evaluation-templates/EvaluationTemplateManager";

type TabType = "skills" | "weights" | "templates" | "logs";

const TABS: { id: TabType; label: string; icon: React.ReactNode }[] = [
    { id: "skills", label: "Kỹ năng", icon: <Award className="h-4 w-4" /> },
    { id: "weights", label: "Trọng số", icon: <Scale className="h-4 w-4" /> },
    { id: "templates", label: "Mẫu phiếu", icon: <FileText className="h-4 w-4" /> },
    { id: "logs", label: "Lịch sử thay đổi", icon: <History className="h-4 w-4" /> },
];

const VALID_SOURCES = ["LMS", "EXAM", "INTERNSHIP", "MENTOR"] as const;

export function AdminManagementPage() {
    const [searchParams] = useSearchParams();
    const initialTabParam = searchParams.get("tab") as TabType | null;
    const validTab: TabType =
        initialTabParam && ["skills", "weights", "templates", "logs"].includes(initialTabParam)
            ? initialTabParam
            : "skills";
    const [tabState, setTabState] = useState<{ param: TabType | null; tab: TabType }>({
        param: validTab,
        tab: validTab,
    });
    const normalizedParamTab: TabType | null =
        initialTabParam && ["skills", "weights", "templates", "logs"].includes(initialTabParam)
            ? initialTabParam
            : null;
    const activeTab =
        tabState.param === normalizedParamTab ? tabState.tab : normalizedParamTab ?? "skills";

    const handleTabChange = useCallback(
        (tab: TabType) => {
            setTabState({ param: normalizedParamTab, tab });
        },
        [normalizedParamTab]
    );
    const [loading, setLoading] = useState(false);
    const pageError = "";

    // =====================================
    // SKILLS STATE
    // =====================================
    const [skills, setSkills] = useState<AdminSkill[]>([]);
    const [skillsLoading, setSkillsLoading] = useState(true);
    const [showSkillModal, setShowSkillModal] = useState(false);
    const [editingSkill, setEditingSkill] = useState<AdminSkill | null>(null);
    const [skillForm, setSkillForm] = useState({ code: "", name: "", group: "" });
    const [skillErrors, setSkillErrors] = useState<{ code?: string; name?: string; group?: string }>({});
    const [skillSearch, setSkillSearch] = useState("");
    const [skillGroupFilter, setSkillGroupFilter] = useState("");
    const [skillActiveFilter, setSkillActiveFilter] = useState<"" | "true" | "false">("");

    // =====================================
    // WEIGHTS STATE
    // =====================================
    const [weights, setWeights] = useState<ScoreWeight[]>([]);
    const [weightsLoading, setWeightsLoading] = useState(true);
    const [weightInputs, setWeightInputs] = useState<Record<string, number>>({});
    const [weightErrors, setWeightErrors] = useState<Record<string, string>>({});
    const [weightsSaving, setWeightsSaving] = useState(false);
    const [weightSum, setWeightSum] = useState(0);

    // =====================================
    // TEMPLATES STATE
    // =====================================
    const [templatesRefreshSignal, setTemplatesRefreshSignal] = useState(0);

    // =====================================
    // LOGS STATE
    // =====================================
    const [logs, setLogs] = useState<ChangeLog[]>([]);
    const [logsLoading, setLogsLoading] = useState(false);
    const [logsPage, setLogsPage] = useState(1);
    const [logsTotal, setLogsTotal] = useState(0);
    const [logFilters, setLogFilters] = useState({
        entity: "",
        entityId: "",
        adminName: "",
        from: "",
        to: "",
    });

    // =====================================
    // HELPERS
    // =====================================
    const formatDate = useCallback((value: string | null | undefined) => {
        if (!value) return "—";
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) return "—";
        return date.toLocaleString("vi-VN");
    }, []);

    // =====================================
    // SKILLS FUNCTIONS
    // =====================================
    const loadSkills = useCallback(async (includeInactive = false) => {
        setSkillsLoading(true);
        try {
            const data = await adminSkillApi.getAll(includeInactive);
            setSkills(Array.isArray(data) ? data : []);
        } catch (error) {
            console.error("Load skills error:", error);
            toast.error("Không thể tải danh sách kỹ năng");
        } finally {
            setSkillsLoading(false);
        }
    }, []);

    const handleSkillSubmit = async () => {
        const errors: { code?: string; name?: string; group?: string } = {};
        if (!skillForm.code.trim()) errors.code = "Mã kỹ năng là bắt buộc";
        if (!skillForm.name.trim()) errors.name = "Tên kỹ năng là bắt buộc";
        if (!skillForm.group.trim()) errors.group = "Nhóm kỹ năng là bắt buộc";

        if (Object.keys(errors).length > 0) {
            setSkillErrors(errors);
            return;
        }

        setSkillErrors({});
        setLoading(true);

        try {
            if (editingSkill) {
                await adminSkillApi.update(editingSkill.id, skillForm);
                toast.success("Cập nhật kỹ năng thành công");
            } else {
                await adminSkillApi.create(skillForm);
                toast.success("Tạo kỹ năng thành công");
            }
            setShowSkillModal(false);
            await loadSkills(true);
        } catch (error: any) {
            const msg = error.response?.data?.message || "Thao tác thất bại";
            toast.error(msg);
        } finally {
            setLoading(false);
        }
    };

    const handleEditSkill = (skill: AdminSkill) => {
        setEditingSkill(skill);
        setSkillForm({ code: skill.code, name: skill.name, group: skill.group });
        setSkillErrors({});
        setShowSkillModal(true);
    };

    const handleDeleteSkill = async (skill: AdminSkill) => {
        if (!confirm(`Bạn có chắc muốn ${skill.active ? "vô hiệu hóa" : "xóa"} kỹ năng "${skill.name}"?`)) return;

        try {
            await adminSkillApi.deactivate(skill.id);
            toast.success(skill.active ? "Đã vô hiệu hóa kỹ năng" : "Đã xóa kỹ năng");
            await loadSkills(true);
        } catch (error: any) {
            const msg = error.response?.data?.message || "Thao tác thất bại";
            toast.error(msg);
        }
    };

    const handleNewSkill = () => {
        setEditingSkill(null);
        setSkillForm({ code: "", name: "", group: "" });
        setSkillErrors({});
        setShowSkillModal(true);
    };

    // =====================================
    // WEIGHTS FUNCTIONS
    // =====================================
    const applyWeightsData = useCallback((data: ScoreWeight[]) => {
        const safeWeights = Array.isArray(data) ? data : [];
        setWeights(safeWeights);
        const inputs: Record<string, number> = {};
        safeWeights.forEach(w => {
            inputs[w.source] = Number(w.weight) || 0;
        });
        setWeightInputs(inputs);
        const sum = Object.values(inputs).reduce((a, b) => a + b, 0);
        setWeightSum(sum);
    }, []);

    const loadWeights = useCallback(async () => {
        setWeightsLoading(true);
        try {
            const data = await adminScoreWeightApi.getAll();
            applyWeightsData(data);
        } catch (error) {
            console.error("Load weights error:", error);
            toast.error("Không thể tải trọng số");
        } finally {
            setWeightsLoading(false);
        }
    }, [applyWeightsData]);

    const handleWeightChange = (source: string, value: number) => {
        const clamped = Math.max(0, Math.min(100, value));
        setWeightInputs(prev => {
            const next = { ...prev, [source]: clamped };
            // Cập nhật weightSum real-time
            const sum = Object.values(next).reduce((a, b) => a + b, 0);
            setWeightSum(sum);
            return next;
        });
        setWeightErrors(prev => {
            const next = { ...prev };
            delete next[source];
            return next;
        });
    };

    // Pure validation for render (no side effects)
    const checkWeightsValid = (inputs: Record<string, number>): boolean => {
        let hasError = false;

        VALID_SOURCES.forEach(source => {
            const value = inputs[source] ?? 0;
            if (value < 0 || value > 100) {
                hasError = true;
            }
        });

        const sum = Object.values(inputs).reduce((a, b) => a + b, 0);
        if (sum !== 100) {
            hasError = true;
        }

        return !hasError;
    };

    // Validation with side effects for save action
    const validateWeights = (): boolean => {
        const errors: Record<string, string> = {};
        let hasError = false;

        VALID_SOURCES.forEach(source => {
            const value = weightInputs[source] ?? 0;
            if (value < 0 || value > 100) {
                errors[source] = "Trọng số phải 0-100";
                hasError = true;
            }
        });

        const sum = Object.values(weightInputs).reduce((a, b) => a + b, 0);
        if (sum !== 100) {
            VALID_SOURCES.forEach(source => {
                if (!errors[source]) {
                    errors[source] = `Tổng phải bằng 100 (hiện tại: ${sum})`;
                }
            });
            hasError = true;
        }

        setWeightErrors(errors);
        return !hasError;
    };

    const handleSaveWeights = async () => {
        if (!validateWeights()) return;

        setWeightsSaving(true);
        try {
            const weightsData: WeightUpdateRequest[] = VALID_SOURCES.map(source => ({
                source,
                weight: weightInputs[source] ?? 0,
            }));
            await adminScoreWeightApi.updateAll({ weights: weightsData });
            toast.success("Cập nhật trọng số thành công");
            await loadWeights();
        } catch (error: any) {
            const msg = error.response?.data?.message || "Cập nhật thất bại";
            toast.error(msg);
        } finally {
            setWeightsSaving(false);
        }
    };

    // =====================================
    // LOGS FUNCTIONS
    // =====================================
    const loadLogs = useCallback(async (page = 1) => {
        setLogsLoading(true);
        try {
            const params: Record<string, unknown> = { page, size: 20 };
            if (logFilters.entity.trim()) params.entity = logFilters.entity.trim();
            if (logFilters.entityId.trim()) params.entityId = logFilters.entityId.trim();
            if (logFilters.adminName.trim()) params.adminNameFilter = logFilters.adminName.trim();
            if (logFilters.from) params.from = `${logFilters.from}T00:00:00Z`;
            if (logFilters.to) params.to = `${logFilters.to}T23:59:59.999Z`;
            const data: ChangeLogsResponse = await adminChangeLogApi.getAll(params);
            const items = Array.isArray(data?.items) ? data.items : [];
            const total = data?.pagination?.totalElements ?? data?.total ?? items.length;
            const currentPage = data?.pagination ? data.pagination.page + 1 : (data?.page ?? page);
            setLogs(items);
            setLogsTotal(total);
            setLogsPage(currentPage);
        } catch (error) {
            console.error("Load logs error:", error);
            toast.error("Không thể tải nhật ký");
        } finally {
            setLogsLoading(false);
        }
    }, [logFilters]);

    // =====================================
    // INITIAL LOAD
    // =====================================
    useEffect(() => {
        let active = true;
        adminSkillApi
            .getAll(true)
            .then((data) => {
                if (!active) return;
                const safeSkills = Array.isArray(data) ? data : [];
                setSkills(safeSkills);
            })
            .catch((error) => {
                if (!active) return;
                console.error("Load skills error:", error);
                toast.error("Không thể tải danh sách kỹ năng");
            })
            .finally(() => {
                if (active) setSkillsLoading(false);
            });

        adminScoreWeightApi
            .getAll()
            .then((data) => {
                if (active) applyWeightsData(data);
            })
            .catch((error) => {
                if (!active) return;
                console.error("Load weights error:", error);
                toast.error("Không thể tải trọng số");
            })
            .finally(() => {
                if (active) setWeightsLoading(false);
            });

        return () => {
            active = false;
        };
    }, [applyWeightsData]);

    useEffect(() => {
        const timer = setTimeout(() => {
            loadLogs(1);
        }, 250);
        return () => clearTimeout(timer);
    }, [loadLogs]);

    // =====================================
    // RENDER
    // =====================================
    return (
        <div className="space-y-6">
            {/* HEADER */}
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-gradient-to-r from-red-600 to-red-700 p-5 shadow-md">
                <div className="flex items-center gap-3">
                    <div className="flex h-12 w-12 items-center justify-center rounded-lg bg-white/15">
                        <Settings className="h-7 w-7 text-white" />
                    </div>
                    <div>
                        <h1 className="text-2xl font-bold text-white">Quản trị hệ thống</h1>
                        <p className="mt-1 text-xs text-white/90">
                            ADMIN • Cấu hình kỹ năng, trọng số, mẫu phiếu, nhật ký thay đổi
                        </p>
                    </div>
                </div>
                <Button
                    variant="outline"
                    leftIcon={<RefreshCw className="h-4 w-4" />}
                    onClick={() => {
                        if (activeTab === "skills") loadSkills(true);
                        if (activeTab === "weights") loadWeights();
                        if (activeTab === "templates") setTemplatesRefreshSignal((n) => n + 1);
                        if (activeTab === "logs") loadLogs(logsPage);
                    }}
                    disabled={loading || skillsLoading || weightsLoading || logsLoading}
                    className="border-red-600 bg-white text-red-600 hover:bg-red-50 hover:text-red-700"
                >
                    Làm mới
                </Button>
            </div>

            {/* TABS */}
            <div className="rounded-lg border border-border bg-surface">
                <div className="border-b border-border overflow-x-auto">
                    <nav className="flex gap-1 p-1 min-w-max" role="tablist">
                        {TABS.map(tab => (
                            <button
                                key={tab.id}
                                role="tab"
                                aria-selected={activeTab === tab.id}
                                onClick={() => handleTabChange(tab.id)}
                                className={`flex items-center gap-2 px-4 py-2.5 rounded-md text-sm font-medium transition-colors whitespace-nowrap ${
                                    activeTab === tab.id
                                        ? "bg-primary text-primary-foreground shadow-sm"
                                        : "text-muted hover:text-foreground hover:bg-accent"
                                }`}
                            >
                                {tab.icon} {tab.label}
                            </button>
                        ))}
                    </nav>
                </div>

                <div className="p-5">
                    {pageError && (
                        <div className="mb-4 flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-danger">
                            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
                            <span>{pageError}</span>
                        </div>
                    )}

                    {/* TAB: SKILLS */}
                    {activeTab === "skills" && (
                        <div className="space-y-4">
                            <div className="flex items-center justify-between">
                                <h2 className="font-semibold">Danh mục kỹ năng ({skills.length})</h2>
                                <Button leftIcon={<Plus className="h-4 w-4" />} onClick={handleNewSkill} disabled={loading}>
                                    Thêm kỹ năng
                                </Button>
                            </div>

                            {/* Search/Filter */}
                            <div className="flex gap-3 sm:flex-row flex-col">
                                <Input
                                    placeholder="Tìm kiếm mã, tên, nhóm..."
                                    value={skillSearch}
                                    onChange={e => setSkillSearch(e.target.value)}
                                    leftIcon={<Search className="h-4 w-4" />}
                                    className="sm:max-w-xs flex-1"
                                />
                                <select
                                    value={skillGroupFilter}
                                    onChange={e => setSkillGroupFilter(e.target.value)}
                                    className="w-40 rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus:border-primary"
                                >
                                    <option value="">Tất cả nhóm</option>
                                    {Array.from(new Set((skills || []).map(s => s.group).filter(Boolean))).map(g => (
                                        <option key={g} value={g}>{g}</option>
                                    ))}
                                </select>
                                <select
                                    value={skillActiveFilter}
                                    onChange={e => setSkillActiveFilter(e.target.value as "" | "true" | "false")}
                                    className="w-36 rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus:border-primary"
                                >
                                    <option value="">Tất cả trạng thái</option>
                                    <option value="true">Hoạt động</option>
                                    <option value="false">Đã vô hiệu hóa</option>
                                </select>
                            </div>

                            {skillsLoading ? (
                                <div className="py-8 text-center text-muted">
                                    <Loader2 className="mx-auto h-6 w-6 animate-spin" />
                                    Đang tải...
                                </div>
                            ) : (
                                <div className="overflow-x-auto">
                                    <table className="w-full min-w-[700px] text-left text-sm">
                                        <thead>
                                            <tr className="border-b border-border text-xs text-muted">
                                                <th className="px-3 py-3">Mã</th>
                                                <th className="px-3 py-3">Tên</th>
                                                <th className="px-3 py-3">Nhóm</th>
                                                <th className="px-3 py-3">Trạng thái</th>
                                                <th className="px-3 py-3 text-right">Thao tác</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {(skills || [])
                                                .filter(s => {
                                                    const search = skillSearch.toLowerCase();
                                                    const matchesSearch = !search ||
                                                        (s.code || "").toLowerCase().includes(search) ||
                                                        (s.name || "").toLowerCase().includes(search) ||
                                                        (s.group || "").toLowerCase().includes(search);
                                                    const matchesGroup = !skillGroupFilter || s.group === skillGroupFilter;
                                                    const matchesActive = !skillActiveFilter || String(s.active) === skillActiveFilter;
                                                    return matchesSearch && matchesGroup && matchesActive;
                                                })
                                                .map(skill => (
                                                <tr key={skill.id} className="border-b border-border-subtle hover:bg-slate-50">
                                                    <td className="px-3 py-3 font-mono text-primary">{skill.code}</td>
                                                    <td className="px-3 py-3 font-medium">{skill.name}</td>
                                                    <td className="px-3 py-3 text-muted">{skill.group}</td>
                                                    <td className="px-3 py-3">
                                                        <Badge variant={skill.active ? "verified" : "outline"}>
                                                            {skill.active ? "Hoạt động" : "Đã vô hiệu hóa"}
                                                        </Badge>
                                                    </td>
                                                    <td className="px-3 py-3 text-right">
                                                        <Button variant="outline" size="sm" onClick={() => handleEditSkill(skill)} disabled={loading}>
                                                            <Edit3 className="h-3.5 w-3.5" />
                                                        </Button>
                                                        <Button variant={skill.active ? "danger" : "outline"} size="sm" onClick={() => handleDeleteSkill(skill)} disabled={loading} className="ml-1">
                                                            <Trash2 className="h-3.5 w-3.5" />
                                                        </Button>
                                                    </td>
                                                </tr>
                                            ))}
                                            {skills.length === 0 && (
                                                <tr>
                                                    <td colSpan={5} className="px-3 py-8 text-center text-muted">Chưa có kỹ năng nào</td>
                                                </tr>
                                            )}
                                        </tbody>
                                    </table>
                                </div>
                            )}
                        </div>
                    )}

                    {/* TAB: WEIGHTS */}
                    {activeTab === "weights" && (
                        <div className="space-y-4">
                            <div className="flex items-center justify-between">
                                <h2 className="font-semibold">Trọng số tính điểm kỹ năng</h2>
                                <Button variant="outline" leftIcon={<RefreshCw className="h-4 w-4" />} onClick={loadWeights} disabled={weightsLoading || weightsSaving}>
                                    Tải lại
                                </Button>
                            </div>

                            <Card>
                                <CardHeader>
                                    <CardTitle>Cấu hình trọng số theo nguồn bằng chứng</CardTitle>
                                    <CardDescription>
                                        Tổng trọng số phải bằng 100. Mỗi nguồn 0-100.
                                    </CardDescription>
                                </CardHeader>
                                <CardContent>
                                    <div className="space-y-3">
                                        {VALID_SOURCES.map(source => {
                                            const weight = (weights || []).find(w => w.source === source);
                                            const currentValue = weightInputs[source] ?? weight?.weight ?? 0;
                                            const error = weightErrors[source];
                                            return (
                                                <div key={source} className="flex items-center gap-4">
                                                    <div className="w-36 font-medium text-sm">{source}</div>
                                                    <div className="flex-1 max-w-xs">
                                                        <input
                                                            type="number"
                                                            min="0"
                                                            max="100"
                                                            step="0.25"
                                                            value={currentValue}
                                                            onChange={e => handleWeightChange(source, parseFloat(e.target.value) || 0)}
                                                            className={`w-full rounded-lg border bg-surface px-3 py-2 text-sm outline-none ${
                                                                error ? "border-danger focus:border-danger" : "border-border focus:border-primary"
                                                            }`}
                                                            aria-invalid={!!error}
                                                        />
                                                        {error && <p className="mt-1 text-xs text-danger">{error}</p>}
                                                    </div>
                                                </div>
                                            );
                                        })}
                                        <div className="flex items-center justify-between pt-3 border-t border-border">
                                            <span className="font-semibold">Tổng:</span>
                                            <span className={`font-bold text-lg ${weightSum === 100 ? "text-success" : "text-danger"}`}>
                                                {weightSum.toFixed(2)} / 100
                                            </span>
                                        </div>
                                    </div>
                                    <div className="mt-4 flex justify-end">
                                        <Button
                                            onClick={handleSaveWeights}
                                            disabled={weightsSaving || !checkWeightsValid(weightInputs)}
                                            isLoading={weightsSaving}
                                        >
                                            Lưu trọng số
                                        </Button>
                                    </div>
                                </CardContent>
                            </Card>
                        </div>
                    )}

                    {/* TAB: TEMPLATES */}
                    {activeTab === "templates" && (
                        <EvaluationTemplateManager
                            mode="ADMIN"
                            refreshSignal={templatesRefreshSignal}
                            onDataChanged={() => {
                                void loadLogs(1);
                            }}
                        />
                    )}

                    {/* TAB: LOGS */}
                    {activeTab === "logs" && (
                        <div className="space-y-4">
                            <h2 className="font-semibold">Nhật ký thay đổi ({logsTotal})</h2>

                            {/* Filters */}
                            <Card>
                                <CardContent className="pt-0">
                                    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
                                        <Input
                                            placeholder="Entity (PROFILE, EVIDENCE...)"
                                            value={logFilters.entity}
                                            onChange={e => setLogFilters(prev => ({ ...prev, entity: e.target.value }))}
                                            leftIcon={<Search className="h-4 w-4" />}
                                        />
                                        <Input
                                            placeholder="Entity ID"
                                            value={logFilters.entityId}
                                            onChange={e => setLogFilters(prev => ({ ...prev, entityId: e.target.value }))}
                                            leftIcon={<Search className="h-4 w-4" />}
                                        />
                                        <Input
                                            placeholder="Tên Admin"
                                            value={logFilters.adminName}
                                            onChange={e => setLogFilters(prev => ({ ...prev, adminName: e.target.value }))}
                                            leftIcon={<Search className="h-4 w-4" />}
                                        />
                                        <Input
                                            type="date"
                                            value={logFilters.from}
                                            onChange={e => setLogFilters(prev => ({ ...prev, from: e.target.value }))}
                                            className="rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus:border-primary"
                                        />
                                        <Input
                                            type="date"
                                            value={logFilters.to}
                                            onChange={e => setLogFilters(prev => ({ ...prev, to: e.target.value }))}
                                            className="rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus:border-primary"
                                        />
                                    </div>
                                </CardContent>
                            </Card>

                            {logsLoading ? (
                                <div className="py-8 text-center text-muted">
                                    <Loader2 className="mx-auto h-6 w-6 animate-spin" />
                                    Đang tải...
                                </div>
                            ) : (
                                <div className="overflow-x-auto">
                                    <table className="w-full min-w-[1000px] text-left text-sm">
                                        <thead>
                                            <tr className="border-b border-border text-xs text-muted">
                                                <th className="px-3 py-3">Entity</th>
                                                <th className="px-3 py-3">Entity ID</th>
                                                <th className="px-3 py-3">Field</th>
                                                <th className="px-3 py-3">Old Value</th>
                                                <th className="px-3 py-3">New Value</th>
                                                <th className="px-3 py-3">Reason</th>
                                                <th className="px-3 py-3">Admin</th>
                                                <th className="px-3 py-3">Time</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {logs.map(log => (
                                                <tr key={log.id} className="border-b border-border-subtle hover:bg-slate-50">
                                                    <td className="px-3 py-3"><Badge variant="outline">{log.entity}</Badge></td>
                                                    <td className="px-3 py-3 text-xs font-mono">{log.entityId.slice(0, 8)}...</td>
                                                    <td className="px-3 py-3">{log.field}</td>
                                                    <td className="px-3 py-3 max-w-[150px] truncate text-muted">{log.oldValue || "—"}</td>
                                                    <td className="px-3 py-3 max-w-[150px] truncate text-primary">{log.newValue || "—"}</td>
                                                    <td className="px-3 py-3 max-w-[200px] truncate text-muted">{log.reason}</td>
                                                    <td className="px-3 py-3 text-xs font-mono">
                                                        {log.adminName ? log.adminName : log.adminId.slice(0, 8) + "..."}
                                                    </td>
                                                    <td className="px-3 py-3 text-xs text-muted">{formatDate(log.createdAt)}</td>
                                                </tr>
                                            ))}
                                            {logs.length === 0 && (
                                                <tr>
                                                    <td colSpan={8} className="px-3 py-8 text-center text-muted">Không có nhật ký nào</td>
                                                </tr>
                                            )}
                                        </tbody>
                                    </table>
                                </div>
                            )}

                            {/* Pagination */}
                            {logsTotal > 20 && (
                                <div className="flex items-center justify-center gap-2">
                                    <Button variant="outline" size="sm" onClick={() => loadLogs(logsPage - 1)} disabled={logsPage <= 1 || logsLoading}>
                                        Trước
                                    </Button>
                                    <span className="text-sm text-muted">Trang {logsPage}</span>
                                    <Button variant="outline" size="sm" onClick={() => loadLogs(logsPage + 1)} disabled={logsPage * 20 >= logsTotal || logsLoading}>
                                        Sau
                                    </Button>
                                </div>
                            )}
                        </div>
                    )}

                </div>
            </div>

            {/* SKILL MODAL */}
            <Modal
                isOpen={showSkillModal}
                onClose={() => setShowSkillModal(false)}
                title={editingSkill ? "Chỉnh sửa kỹ năng" : "Thêm kỹ năng mới"}
                closeOnOverlayClick={!loading}
                footer={
                    <>
                        <Button variant="outline" onClick={() => setShowSkillModal(false)} disabled={loading}>
                            Hủy
                        </Button>
                        <Button onClick={handleSkillSubmit} isLoading={loading} disabled={loading}>
                            {editingSkill ? "Cập nhật" : "Tạo mới"}
                        </Button>
                    </>
                }
            >
                <div className="space-y-4">
                    <div>
                        <label className="mb-2 block text-sm font-medium">Mã kỹ năng *</label>
                        <Input
                            value={skillForm.code}
                            onChange={e => setSkillForm(prev => ({ ...prev, code: e.target.value.toUpperCase() }))}
                            placeholder="VD: JAVA, SPRING_BOOT"
                            maxLength={50}
                            disabled={!!editingSkill}
                            aria-invalid={!!skillErrors.code}
                            className={skillErrors.code ? "border-danger focus:border-danger" : ""}
                        />
                        {skillErrors.code && <p className="mt-1 text-xs text-danger" role="alert">{skillErrors.code}</p>}
                    </div>
                    <div>
                        <label className="mb-2 block text-sm font-medium">Tên kỹ năng *</label>
                        <Input
                            value={skillForm.name}
                            onChange={e => setSkillForm(prev => ({ ...prev, name: e.target.value }))}
                            placeholder="VD: Java Core, Spring Boot"
                            maxLength={100}
                            aria-invalid={!!skillErrors.name}
                            className={skillErrors.name ? "border-danger focus:border-danger" : ""}
                        />
                        {skillErrors.name && <p className="mt-1 text-xs text-danger" role="alert">{skillErrors.name}</p>}
                    </div>
                    <div>
                        <label className="mb-2 block text-sm font-medium">Nhóm kỹ năng *</label>
                        <Input
                            value={skillForm.group}
                            onChange={e => setSkillForm(prev => ({ ...prev, group: e.target.value }))}
                            placeholder="VD: Programming, Framework, Database"
                            maxLength={50}
                            aria-invalid={!!skillErrors.group}
                            className={skillErrors.group ? "border-danger focus:border-danger" : ""}
                        />
                        {skillErrors.group && <p className="mt-1 text-xs text-danger" role="alert">{skillErrors.group}</p>}
                    </div>
                </div>
            </Modal>
        </div>
    );
}

export default AdminManagementPage;