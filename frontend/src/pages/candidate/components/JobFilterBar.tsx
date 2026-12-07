import React, { useMemo, useState, useRef, useEffect } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Search,
  MapPin,
  Briefcase,
  Layers,
  RotateCcw,
  SlidersHorizontal,
  X,
  ChevronDown,
  ArrowUpDown,
  Code2,
} from "lucide-react";
import { jobsApi } from "../../../api/endpoints/jobs.api";
import { toCanonicalSkillCode } from "../../../utils/skillUtils";
import { cn } from "../../../utils/cn";

export interface JobFilters {
  q: string;
  position: string;
  city: string;
  type: string;
  level: string;
  skillIds: string[];
  sort: "newest" | "match";
}

interface JobFilterBarProps {
  filters: JobFilters;
  isCandidate: boolean;
  onChange: (filters: JobFilters) => void;
  onReset: () => void;
  totalResults: number;
}

const CITY_OPTIONS = [
  { value: "", label: "Tất cả thành phố" },
  { value: "Hà Nội", label: "Hà Nội" },
  { value: "Hồ Chí Minh", label: "TP. Hồ Chí Minh" },
  { value: "Đà Nẵng", label: "Đà Nẵng" },
];

const JOB_TYPE_OPTIONS = [
  { value: "", label: "Tất cả hình thức" },
  { value: "FULL_TIME", label: "Toàn thời gian (Full-time)" },
  { value: "PART_TIME", label: "Bán thời gian (Part-time)" },
  { value: "INTERNSHIP", label: "Thực tập (Internship)" },
];

const LEVEL_OPTIONS = [
  { value: "", label: "Tất cả cấp bậc" },
  { value: "INTERN", label: "Thực tập sinh (Intern)" },
  { value: "FRESHER", label: "Mới tốt nghiệp (Fresher)" },
  { value: "JUNIOR", label: "Junior" },
  { value: "MIDDLE", label: "Middle" },
  { value: "SENIOR", label: "Senior" },
];

export const JobFilterBar: React.FC<JobFilterBarProps> = ({
  filters,
  isCandidate,
  onChange,
  onReset,
  totalResults,
}) => {
  const { data: jobSkillsList = [] } = useQuery({
    queryKey: ["jobs", "catalog-skills-from-jds"],
    queryFn: async () => {
      const res: any = await jobsApi.getJobs({ size: 200, page: 0 });
      const items = res?.data?.items ?? res?.items ?? [];
      const map = new Map<string, { id: string; code: string; name: string }>();
      for (const job of items) {
        if (Array.isArray(job.jobSkills)) {
          for (const js of job.jobSkills) {
            const code = toCanonicalSkillCode(js.skillName, js.skillCode || js.skillId);
            if (code && !map.has(code)) {
              map.set(code, {
                id: code,
                code,
                name: js.skillName || code,
              });
            }
          }
        }
      }
      return Array.from(map.values()).sort((a, b) => a.name.localeCompare(b.name, "vi"));
    },
    staleTime: 5 * 60 * 1000,
  });

  const catalogSkills = jobSkillsList;

  const [skillOpen, setSkillOpen] = useState(false);
  const [skillSearch, setSkillSearch] = useState("");
  const skillDropdownRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (skillDropdownRef.current && !skillDropdownRef.current.contains(e.target as Node)) {
        setSkillOpen(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);

  const filteredCatalogSkills = useMemo(() => {
    const kw = skillSearch.trim().toLowerCase();
    if (!kw) return catalogSkills;
    const kwNormalized = kw.replace(/[\s_-]+/g, "");
    return catalogSkills.filter((s) => {
      const name = s.name.toLowerCase();
      const code = (s.code || "").toLowerCase();
      const canonical = toCanonicalSkillCode(s.code || s.name || String(s.id)).toLowerCase();
      return (
        name.includes(kw) ||
        code.includes(kw) ||
        canonical.includes(kw) ||
        canonical.replace(/[_-]+/g, "").includes(kwNormalized)
      );
    });
  }, [catalogSkills, skillSearch]);

  const hasActiveFilters = Boolean(
    filters.q ||
      filters.position ||
      filters.city ||
      filters.type ||
      filters.level ||
      filters.skillIds.length > 0
  );

  const handleFieldChange = <K extends keyof JobFilters>(field: K, value: JobFilters[K]) => {
    onChange({
      ...filters,
      [field]: value,
    });
  };

  const toggleSkill = (codeOrId: string) => {
    const exists = filters.skillIds.includes(codeOrId);
    const next = exists
      ? filters.skillIds.filter((s) => s !== codeOrId)
      : [...filters.skillIds, codeOrId];
    handleFieldChange("skillIds", next);
  };

  const activeTags = useMemo(() => {
    const tags: Array<{ key: keyof JobFilters; label: string; displayValue: string }> = [];
    if (filters.q.trim()) tags.push({ key: "q", label: "Từ khóa", displayValue: filters.q.trim() });
    if (filters.position.trim()) tags.push({ key: "position", label: "Vị trí", displayValue: filters.position.trim() });
    if (filters.city) tags.push({ key: "city", label: "Thành phố", displayValue: filters.city });
    if (filters.type) {
      const opt = JOB_TYPE_OPTIONS.find((o) => o.value === filters.type);
      tags.push({ key: "type", label: "Hình thức", displayValue: opt ? opt.label : filters.type });
    }
    if (filters.level) {
      const opt = LEVEL_OPTIONS.find((o) => o.value === filters.level);
      tags.push({ key: "level", label: "Cấp bậc", displayValue: opt ? opt.label : filters.level });
    }
    if (filters.skillIds.length > 0) {
      tags.push({ key: "skillIds", label: "Kỹ năng", displayValue: filters.skillIds.join(", ") });
    }
    return tags;
  }, [filters]);

  return (
    <div className="bg-surface border border-border rounded-2xl p-4 sm:p-5 shadow-xs space-y-3.5">
      {/* Row 1: Search q + Position + Sort */}
      <div className="flex flex-col lg:flex-row gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
          <input
            type="text"
            value={filters.q}
            onChange={(e) => handleFieldChange("q", e.target.value)}
            placeholder="Tìm theo tiêu đề việc làm, tên công ty..."
            className="w-full h-11 pl-10 pr-9 rounded-xl border border-border bg-background text-sm text-foreground placeholder:text-muted focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all"
          />
          {filters.q && (
            <button
              type="button"
              onClick={() => handleFieldChange("q", "")}
              aria-label="Xóa từ khóa"
              className="absolute right-3 top-1/2 -translate-y-1/2 p-1 text-muted hover:text-foreground rounded-md hover:bg-surface cursor-pointer"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>

        <div className="relative w-full lg:w-56">
          <Briefcase className="absolute left-3.5 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
          <input
            type="text"
            value={filters.position}
            onChange={(e) => handleFieldChange("position", e.target.value)}
            placeholder="Vị trí (VD: Backend)..."
            className="w-full h-11 pl-10 pr-8 rounded-xl border border-border bg-background text-sm text-foreground placeholder:text-muted focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all"
          />
          {filters.position && (
            <button
              type="button"
              onClick={() => handleFieldChange("position", "")}
              aria-label="Xóa vị trí"
              className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 text-muted hover:text-foreground rounded-md cursor-pointer"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>

        <div className="flex items-center gap-2">
          <div
            className="inline-flex items-center rounded-xl border border-border bg-background p-1 h-11"
            title={!isCandidate ? "Đăng nhập bằng tài khoản ứng viên để sắp xếp theo độ phù hợp" : undefined}
          >
            <ArrowUpDown className="h-3.5 w-3.5 text-muted ml-2 mr-1.5" />
            <button
              type="button"
              onClick={() => handleFieldChange("sort", "newest")}
              className={cn(
                "px-3 py-1.5 text-xs font-medium rounded-lg transition-all cursor-pointer",
                filters.sort === "newest"
                  ? "bg-primary text-white shadow-xs"
                  : "text-muted hover:text-foreground"
              )}
            >
              Mới nhất
            </button>
            <button
              type="button"
              disabled={!isCandidate}
              title={!isCandidate ? "Chỉ khả dụng khi đăng nhập tài khoản ứng viên" : "Sắp xếp theo % phù hợp"}
              onClick={() => isCandidate && handleFieldChange("sort", "match")}
              className={cn(
                "px-3 py-1.5 text-xs font-medium rounded-lg transition-all",
                !isCandidate
                  ? "text-muted/50 cursor-not-allowed"
                  : filters.sort === "match"
                    ? "bg-primary text-white shadow-xs cursor-pointer"
                    : "text-muted hover:text-foreground cursor-pointer"
              )}
            >
              Phù hợp nhất
            </button>
          </div>

          {hasActiveFilters && (
            <button
              type="button"
              onClick={onReset}
              className="h-11 px-3.5 rounded-xl border border-border bg-background text-xs font-semibold text-muted hover:text-danger hover:border-danger/40 hover:bg-danger/5 transition-all flex items-center gap-1.5 shrink-0 cursor-pointer"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              <span>Xóa lọc</span>
            </button>
          )}
        </div>
      </div>

      {/* Row 2: City + Type + Level + Skills */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2.5">
        <div className="relative">
          <MapPin className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
          <select
            value={filters.city}
            onChange={(e) => handleFieldChange("city", e.target.value)}
            aria-label="Lọc theo thành phố"
            className={cn(
              "w-full h-10 pl-8 pr-8 rounded-xl border text-xs font-medium appearance-none transition-all cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary",
              filters.city
                ? "border-primary/50 bg-primary/5 text-primary font-semibold"
                : "border-border bg-background text-foreground hover:border-border-strong"
            )}
          >
            {CITY_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
          <ChevronDown className="absolute right-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
        </div>

        <div className="relative">
          <Briefcase className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
          <select
            value={filters.type}
            onChange={(e) => handleFieldChange("type", e.target.value)}
            aria-label="Lọc theo hình thức"
            className={cn(
              "w-full h-10 pl-8 pr-8 rounded-xl border text-xs font-medium appearance-none transition-all cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary",
              filters.type
                ? "border-primary/50 bg-primary/5 text-primary font-semibold"
                : "border-border bg-background text-foreground hover:border-border-strong"
            )}
          >
            {JOB_TYPE_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
          <ChevronDown className="absolute right-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
        </div>

        <div className="relative">
          <Layers className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
          <select
            value={filters.level}
            onChange={(e) => handleFieldChange("level", e.target.value)}
            aria-label="Lọc theo cấp bậc"
            className={cn(
              "w-full h-10 pl-8 pr-8 rounded-xl border text-xs font-medium appearance-none transition-all cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary",
              filters.level
                ? "border-primary/50 bg-primary/5 text-primary font-semibold"
                : "border-border bg-background text-foreground hover:border-border-strong"
            )}
          >
            {LEVEL_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
          <ChevronDown className="absolute right-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
        </div>

        {/* Searchable Multi-select Skills Dropdown */}
        <div className="relative" ref={skillDropdownRef}>
          <button
            type="button"
            onClick={() => setSkillOpen((prev) => !prev)}
            className={cn(
              "w-full h-10 pl-8 pr-8 rounded-xl border text-xs font-medium text-left truncate transition-all cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary",
              filters.skillIds.length > 0
                ? "border-primary/50 bg-primary/5 text-primary font-semibold"
                : "border-border bg-background text-foreground hover:border-border-strong"
            )}
          >
            <Code2 className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
            <span>
              {filters.skillIds.length > 0
                ? `Kỹ năng (${filters.skillIds.length} đã chọn)`
                : "Tất cả kỹ năng"}
            </span>
            <ChevronDown className="absolute right-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
          </button>

          {skillOpen && (
            <div className="absolute z-30 mt-1.5 w-full min-w-[240px] rounded-xl border border-border bg-surface shadow-lg p-2 space-y-2">
              <div className="relative">
                <Search className="absolute left-2.5 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
                <input
                  type="text"
                  value={skillSearch}
                  onChange={(e) => setSkillSearch(e.target.value)}
                  placeholder="Gõ tên kỹ năng để lọc..."
                  autoFocus
                  className="w-full h-8 pl-8 pr-7 rounded-lg border border-border bg-background text-xs text-foreground placeholder:text-muted focus:outline-none focus:border-primary"
                />
                {skillSearch && (
                  <button
                    type="button"
                    onClick={() => setSkillSearch("")}
                    className="absolute right-2 top-1/2 -translate-y-1/2 text-muted hover:text-foreground cursor-pointer"
                  >
                    <X className="h-3 w-3" />
                  </button>
                )}
              </div>

              <div className="max-h-56 overflow-y-auto space-y-0.5">
                {filteredCatalogSkills.length === 0 ? (
                  <p className="text-xs text-muted text-center py-3">Không tìm thấy kỹ năng phù hợp</p>
                ) : (
                  filteredCatalogSkills.map((sk) => {
                    const code = sk.code;
                    const selected = filters.skillIds.includes(code);
                    return (
                      <label
                        key={sk.id}
                        className={cn(
                          "flex items-center gap-2 px-2.5 py-1.5 rounded-lg text-xs cursor-pointer transition-colors",
                          selected ? "bg-primary/10 text-primary font-semibold" : "hover:bg-background text-foreground"
                        )}
                      >
                        <input
                          type="checkbox"
                          checked={selected}
                          onChange={() => toggleSkill(code)}
                          className="rounded border-border text-primary focus:ring-primary/20"
                        />
                        <span className="truncate">{sk.name}</span>
                      </label>
                    );
                  })
                )}
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Row 4: Active Filter Tags & Results Summary */}
      <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-border-subtle">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="inline-flex items-center gap-1 text-xs font-medium text-muted mr-1">
            <SlidersHorizontal className="h-3 w-3" />
            <span>{hasActiveFilters ? "Đang lọc:" : "Tất cả việc làm:"}</span>
          </span>

          {activeTags.map((tag) => (
            <span
              key={tag.key}
              className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-primary/10 text-primary text-[11px] font-semibold border border-primary/20"
            >
              <span>
                {tag.label}: {tag.displayValue}
              </span>
              <button
                type="button"
                onClick={() =>
                  handleFieldChange(
                    tag.key,
                    (tag.key === "skillIds" ? [] : "") as JobFilters[typeof tag.key]
                  )
                }
                aria-label={`Bỏ lọc ${tag.label}`}
                className="hover:text-danger cursor-pointer"
              >
                <X className="h-3 w-3" />
              </button>
            </span>
          ))}
        </div>

        <span className="text-xs text-muted">
          Tìm thấy <strong className="text-foreground">{totalResults}</strong> tin tuyển dụng phù hợp
        </span>
      </div>
    </div>
  );
};
