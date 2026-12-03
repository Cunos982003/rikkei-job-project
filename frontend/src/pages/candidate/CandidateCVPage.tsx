import { useState, useEffect, useMemo, useRef } from "react";
import { toast } from "sonner";
import { api } from "../../api/client";
import { useAuthStore } from "../../store/useAuthStore";
import { Card, CardHeader, CardTitle, CardDescription, CardContent } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Badge } from "../../components/common/Badge";
import {
  FileText,
  Plus,
  Edit2,
  Trash2,
  Eye,
  Download,
  ExternalLink,
  Loader2,
  X,
  ChevronLeft,
  ChevronDown,
  Settings,
  Copy,
  Check,
  AlertCircle,
  Target,
  LayoutDashboard,
  QrCode,
  Sparkles,
  Minus,
  RotateCcw,
  GripVertical,
} from "lucide-react";
import { QRCodeSVG } from "qrcode.react";
import { AIDraftCompareModal } from "../../components/cv/AIDraftCompareModal";
import { ConfirmDialog } from "../../components/common/ConfirmDialog";
import { Modal } from "../../components/common/Modal";
import { fetchRecommendations } from "../../api/endpoints/career.api";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  DndContext,
  closestCenter,
  KeyboardSensor,
  PointerSensor,
  useSensor,
  useSensors,
  type DragEndEvent,
} from "@dnd-kit/core";
import { arrayMove, SortableContext, sortableKeyboardCoordinates, verticalListSortingStrategy, useSortable } from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import {
  type CV,
  type CVSectionDto,
  type SectionType,
  type CreateCVRequest,
  type UpdateCVRequest,
  type UpdateCVSectionRequest,
  type GeneratePDFResponse,
  type SectionPreviewData,
  type EducationPreview,
  type ProjectPreview,
  type CertificatePreview,
  type SkillPreview,
  type InternshipPreview,
  type SummaryPreview,
  type ReorderCVSectionsRequest,
  type CandidateProfile,
  getMyCVs,
  createCV,
  updateCV,
  deleteCV,
  upsertCVSection,
  deleteCVSection,
  getCVPreview,
  generateCVPDF,
  downloadPublicPdf,
  downloadPrivatePdf,
  reorderCVSections,
} from "../../api/endpoints/profile.api";
import { profileApi } from "../../api/endpoints/profile.api";
import type { ApiResponse } from "../../api/types/api";
import { candidateKeys } from "../../api/queryKeys";
const SECTION_TYPES: { type: SectionType; label: string; icon: React.ReactNode; description: string }[] = [
  { type: "SUMMARY", label: "Tóm tắt", icon: <FileText className="h-4 w-4" />, description: "Mục tiêu nghề nghiệp, điểm mạnh chính" },
  { type: "SKILLS", label: "Kỹ năng", icon: <Target className="h-4 w-4" />, description: "Kỹ năng chuyên môn, mềm, ngôn ngữ" },
  { type: "EDUCATION", label: "Học vấn", icon: <LayoutDashboard className="h-4 w-4" />, description: "Trình độ đào tạo, chứng chỉ, khóa học" },
  { type: "PROJECTS", label: "Dự án", icon: <LayoutDashboard className="h-4 w-4" />, description: "Dự án tiêu biểu, vai trò, công nghệ" },
  { type: "CERTIFICATES", label: "Chứng chỉ", icon: <FileText className="h-4 w-4" />, description: "Chứng chỉ chuyên ngành, đào tạo" },
  { type: "INTERNSHIP", label: "Thực tập", icon: <Target className="h-4 w-4" />, description: "Kinh nghiệm thực tập, đề tài, nhóm" },
];

const SECTION_ORDER = ["SUMMARY", "SKILLS", "EDUCATION", "PROJECTS", "CERTIFICATES", "INTERNSHIP"] as const;

function getSectionLabel(type: SectionType): string {
  return SECTION_TYPES.find(s => s.type === type)?.label || type;
}

function getSectionIcon(type: SectionType): React.ReactNode {
  return SECTION_TYPES.find(s => s.type === type)?.icon || <FileText className="h-4 w-4" />;
}

function sortSections<T extends { sortOrder: number }>(sections: T[]): T[] {
  return [...sections].sort((a, b) => a.sortOrder - b.sortOrder);
}

// SortableSectionRow component for drag-and-drop reordering
interface SortableSectionRowProps {
  section: CVSectionDto;
  editingCV: CV;
  openSectionModal: (section?: CVSectionDto, cv?: CV) => void;
  handleDeleteSection: (cvId: string, sectionType: SectionType) => void;
  getAvailableItems: (sectionType: SectionType) => any[];
  setAiDraftTarget: (target: {
    cvId: string;
    section: "SUMMARY" | "PROJECT";
    sectionTitle: string;
    projectId?: string | null;
    currentText: string;
  } | null) => void;
  profileData: { data: { summary?: string } } | undefined;
  portfolioData: { data: any[] } | undefined;
  onToggleIncluded: (cvId: string, sectionId: string, included: boolean) => void;
}

function SortableSectionRow({
  section,
  editingCV,
  openSectionModal,
  handleDeleteSection,
  getAvailableItems,
  setAiDraftTarget,
  profileData,
  portfolioData,
  onToggleIncluded
}: SortableSectionRowProps) {
  const {
    attributes,
    listeners,
    setNodeRef,
    transform,
    transition,
    isDragging,
  } = useSortable({ id: section.id });

  const style = {
    transform: CSS.Transform.toString(transform),
    transition,
    opacity: isDragging ? 0.5 : 1,
  };

  const label = getSectionLabel(section.sectionType);
  const isIncluded = section.included ?? true;
  const itemCount = section.itemIds?.length || 0;
  const availableItems = getAvailableItems(section.sectionType).length;

  return (
    <div ref={setNodeRef} style={style}>
      <div className={`flex items-center gap-4 p-4 rounded-lg border transition-all ${isDragging ? "bg-primary/5 shadow-lg" : "bg-slate-50 border-primary/20"}`}>
        <div
          className="p-2 rounded-lg bg-primary/10 text-primary shrink-0 cursor-grab active:cursor-grabbing"
          {...attributes}
          {...listeners}
          aria-label={`Kéo để sắp xếp ${label}`}
        >
          <GripVertical className="h-5 w-5" />
        </div>
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2">
            <span className="font-medium text-foreground">{label}</span>
            <Badge variant={isIncluded ? "default" : "outline"} size="sm">
              {isIncluded ? "Đã bật" : "Đã ẩn"}
            </Badge>
          </div>
          <p className="text-xs text-muted mt-0.5">{SECTION_TYPES.find(s => s.type === section.sectionType)?.description || ""}</p>
          <p className="text-xs text-muted mt-1">
            {availableItems > 0 ? `${itemCount} / ${availableItems} mục` : `${itemCount} mục đã chọn`}
          </p>
        </div>
        <div className="flex items-center gap-2 shrink-0">
          <input
            type="checkbox"
            checked={isIncluded}
            onChange={(e) => onToggleIncluded(editingCV.id, section.id, e.target.checked)}
            className="h-4 w-4 rounded border-border text-primary focus:ring-primary"
            title={isIncluded ? "Ẩn phần này" : "Hiện phần này"}
          />
          {section.sectionType === "SUMMARY" && editingCV && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              leftIcon={<Sparkles className="h-3.5 w-3.5 text-primary" />}
              onClick={() =>
                setAiDraftTarget({
                  cvId: editingCV.id,
                  section: "SUMMARY",
                  sectionTitle: "Giới thiệu bản thân",
                  currentText: profileData?.data?.summary || "",
                })
              }
            >
              AI viết giúp
            </Button>
          )}
          {section.sectionType === "PROJECTS" && editingCV && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              leftIcon={<Sparkles className="h-3.5 w-3.5 text-primary" />}
              onClick={() => {
                const projects = portfolioData?.data ?? [];
                if (projects.length === 0) {
                  toast.warning("Bạn chưa có dự án nào trong hồ sơ. Hãy thêm dự án trước khi dùng AI viết giúp.");
                  return;
                }
                setAiDraftTarget({
                  cvId: editingCV.id,
                  section: "PROJECT",
                  sectionTitle: "Dự án",
                  projectId: null,
                  currentText: "",
                });
              }}
            >
              AI viết giúp
            </Button>
          )}
          <Button
            variant="outline"
            size="sm"
            leftIcon={<Edit2 className="h-3.5 w-3.5" />}
            onClick={() => openSectionModal(section, editingCV)}
          >
            Chỉnh sửa
          </Button>
          <Button
            variant="ghost"
            size="sm"
            className="h-7 w-7 p-0 text-rose-500 hover:bg-rose-50"
            onClick={() => handleDeleteSection(editingCV.id, section.sectionType)}
            title="Xóa phần"
          >
            <Trash2 className="h-3.5 w-3.5" />
          </Button>
        </div>
      </div>
    </div>
  );
}

// A4Preview Component with ResizeObserver for proper scaling
interface A4PreviewProps {
  cv: CV | null;
  cvForm: CreateCVRequest & { isPublic?: boolean };
  sections: SectionPreviewData[];
  publicBaseUrl: string;
}

function A4Preview({
  cv,
  cvForm,
  sections,
  publicBaseUrl,
}: A4PreviewProps) {
  const previewContainerRef = useRef<HTMLDivElement>(null);
  const a4PageRef = useRef<HTMLDivElement>(null);
  const [scale, setScale] = useState(1);

  // ResizeObserver to scale A4 page to fit container
  useEffect(() => {
    const container = previewContainerRef.current;
    const a4Page = a4PageRef.current;
    if (!container || !a4Page) return;

    const updateScale = () => {
      const containerWidth = container.clientWidth;
      const containerHeight = container.clientHeight;
      // A4 dimensions: 210mm x 297mm, aspect ratio 210/297 ≈ 0.707
      const a4AspectRatio = 210 / 297;
      const containerAspectRatio = containerWidth / containerHeight;

      let newScale = 1;
      if (containerAspectRatio > a4AspectRatio) {
        // Container is wider relative to height - fit to height
        newScale = containerHeight / 297;
      } else {
        // Container is taller relative to width - fit to width
        newScale = containerWidth / 210;
      }
      // Apply some padding (90% of available space)
      newScale = Math.min(newScale * 0.9, 1.5);
      setScale(newScale);
    };

    updateScale();

    const resizeObserver = new ResizeObserver(updateScale);
    resizeObserver.observe(container);

    return () => {
      resizeObserver.disconnect();
    };
  }, []);

  const handleZoomIn = () => setScale((prev) => Math.min(prev * 1.1, 3));
  const handleZoomOut = () => setScale((prev) => Math.max(prev * 0.9, 0.3));
  const handleZoomReset = () => setScale(1);

  const cvTitle = cv?.title || cvForm.title || "CV mới";
  const targetPosition = cv?.targetPosition || cvForm.targetPosition;
  const isPublic = cv?.isPublic ?? cvForm.isPublic ?? false;
  const publicToken = cv?.publicToken;

  const sortedSections = sections
    .filter((s) => s.included)
    .sort((a, b) => {
      const orderA = SECTION_ORDER.indexOf(a.sectionType);
      const orderB = SECTION_ORDER.indexOf(b.sectionType);
      if (orderA !== orderB) return orderA - orderB;
      return a.sortOrder - b.sortOrder;
    });

  return (
    <Card className="sticky top-6 h-[calc(100vh-8rem)] flex flex-col">
      <CardHeader className="flex-shrink-0">
        <div className="flex items-center justify-between">
          <CardTitle className="flex items-center gap-2">
            <Eye className="h-5 w-5 text-primary" />
            <span>Xem trước A4</span>
          </CardTitle>
          <div className="flex items-center gap-2">
            <Badge variant="outline" size="sm" className="gap-1">
              <span>Zoom: {Math.round(scale * 100)}%</span>
            </Badge>
            <div className="flex items-center gap-1 p-1 bg-slate-100 rounded-lg">
              <Button
                variant="ghost"
                size="sm"
                onClick={handleZoomOut}
                className="h-7 w-7"
                aria-label="Zoom out"
              >
                <Minus className="h-3.5 w-3.5" />
              </Button>
              <Button
                variant="ghost"
                size="sm"
                onClick={handleZoomReset}
                className="h-7 w-7"
                aria-label="Reset zoom"
              >
                <RotateCcw className="h-3.5 w-3.5" />
              </Button>
              <Button
                variant="ghost"
                size="sm"
                onClick={handleZoomIn}
                className="h-7 w-7"
                aria-label="Zoom in"
              >
                <Plus className="h-3.5 w-3.5" />
              </Button>
            </div>
          </div>
        </div>
        <CardDescription className="text-xs">A4 preview - dữ liệu live từ hồ sơ</CardDescription>
      </CardHeader>
      <CardContent className="flex-1 overflow-auto p-0 bg-slate-100">
        {/* A4 Preview Area */}
        <div
          ref={previewContainerRef}
          className="flex items-center justify-center min-h-[700px] p-4"
        >
          <div
            ref={a4PageRef}
            className="w-full max-w-[210mm] bg-white shadow-xl"
            style={{
              aspectRatio: "210/297",
              transform: `scale(${scale})`,
              transformOrigin: "top center",
            }}
          >
            <div className="p-6 h-full overflow-auto">
              {/* Preview Header */}
              <div className="mb-6 pb-4 border-b border-border">
                <h1 className="text-2xl font-bold text-foreground mb-1">{cvTitle}</h1>
                {targetPosition && (
                  <p className="text-sm text-primary font-medium">{targetPosition}</p>
                )}
              </div>

              {/* Preview Sections */}
              {sortedSections.length > 0 ? (
                <div className="space-y-5">
                  {sortedSections.map((sectionPreview) => renderPreviewSection(sectionPreview, {}))}
                </div>
              ) : (
                <div className="text-center py-12 text-muted">
                  <FileText className="h-12 w-12 mx-auto mb-3 text-slate-300" />
                  <p>Chưa có phần nào được bật</p>
                  <p className="text-xs mt-1">Thêm và bật các phần từ bên trái để xem preview</p>
                </div>
              )}

              {/* QR Code in Preview */}
              {isPublic && publicToken && (
                <div className="mt-8 pt-4 border-t border-border text-center">
                  <div className="inline-flex flex-col items-center gap-2 p-3 bg-slate-50 rounded-lg border border-border">
                    <QRCodeSVG
                      value={`${publicBaseUrl}/p/${publicToken}`}
                      size={80}
                      level="M"
                      includeMargin={true}
                    />
                    <p className="text-xs text-muted">Quét để xem CV công khai</p>
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      </CardContent>
    </Card>
  );
}

// ===== Shared Helper Functions (used by both CandidateCVPage and A4Preview) =====

interface RenderPreviewSectionOptions {
  onAiDraftTarget?: (target: {
    cvId: string;
    section: "SUMMARY" | "PROJECT";
    sectionTitle: string;
    projectId?: string | null;
    currentText: string;
  }) => void;
  editingCV?: CV | null;
  profileData?: CandidateProfile | undefined;
}

function renderPreviewSection(
  sectionPreview: SectionPreviewData,
  options: RenderPreviewSectionOptions = {}
) {
  const { onAiDraftTarget, editingCV, profileData } = options;

  if (!sectionPreview.included) return null;

  const { sectionType, data } = sectionPreview;
  const icon = getSectionIcon(sectionType);
  const label = getSectionLabel(sectionType);

  // Check if data has actual content (not empty array)
  const hasContent = data && (
    Array.isArray(data) ? data.length > 0 : Object.keys(data).length > 0
  );

  return (
    <div key={sectionType} className="space-y-3">
      <div className="flex items-center gap-2 pb-2 border-b border-border">
        {icon}
        <h3 className="text-base font-semibold text-foreground">{label}</h3>
      </div>
      <div className="pt-1 space-y-2">
        {hasContent ? renderSectionContent(sectionType, data, { onAiDraftTarget, editingCV, profileData }) : (
          <p className="text-xs text-muted">Chưa có nội dung được chọn</p>
        )}
      </div>
    </div>
  );
}

function renderSectionContent(
  sectionType: SectionType,
  data: any,
  options: RenderPreviewSectionOptions = {}
) {
  const { onAiDraftTarget, editingCV, profileData } = options;

  switch (sectionType) {
    case "SUMMARY":
      return (
        <div className="space-y-2">
          <div className="text-sm whitespace-pre-wrap text-foreground/80">
            {(data as SummaryPreview).summary || "Chưa có tóm tắt"}
          </div>
          {editingCV && onAiDraftTarget && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              leftIcon={<Sparkles className="h-3.5 w-3.5 text-primary" />}
              onClick={() =>
                onAiDraftTarget({
                  cvId: editingCV.id,
                  section: "SUMMARY",
                  sectionTitle: "Giới thiệu bản thân",
                  currentText: (data as SummaryPreview).summary || profileData?.summary || "",
                })
              }
            >
              AI viết giúp
            </Button>
          )}
        </div>
      );
    case "EDUCATION":
      return (
        <div className="space-y-3">
          {(data as EducationPreview[])?.map((edu, idx) => (
            <div key={idx} className="border-l-2 border-border pl-3 space-y-1">
              <p className="font-medium text-sm">{edu.school}</p>
              <p className="text-xs text-muted">{edu.major} | {edu.fromDate} - {edu.toDate || "Hiện tại"}</p>
              {edu.gpa && <p className="text-xs text-muted">GPA: {edu.gpa}</p>}
              {edu.note && <p className="text-xs text-muted">{edu.note}</p>}
            </div>
          )) || <p className="text-xs text-muted">Chưa có học vấn nào được chọn</p>}
        </div>
      );
    case "PROJECTS":
      return (
        <div className="space-y-3">
          {(data as ProjectPreview[])?.map((proj, idx) => (
            <div key={idx} className="border-l-2 border-border pl-3 space-y-1">
              <p className="font-medium text-sm">{proj.name}</p>
              {proj.role && <p className="text-xs text-muted">Vai trò: {proj.role}</p>}
              {proj.techStack && <p className="text-xs text-muted">Công nghệ: {proj.techStack}</p>}
              {proj.description && <p className="text-xs text-foreground/80">{proj.description}</p>}
              {editingCV && onAiDraftTarget && proj.id && (
                <div className="pt-1">
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    className="h-7 px-2 text-xs text-primary"
                    leftIcon={<Sparkles className="h-3 w-3" />}
                    onClick={() =>
                      onAiDraftTarget({
                        cvId: editingCV.id,
                        section: "PROJECT",
                        sectionTitle: `Dự án: ${proj.name}`,
                        projectId: proj.id,
                        currentText: proj.description || "",
                      })
                    }
                  >
                    AI viết giúp
                  </Button>
                </div>
              )}
              <div className="flex gap-2 mt-1">
                {proj.repoUrl && <a href={proj.repoUrl} target="_blank" rel="noopener noreferrer" className="text-xs text-primary underline">Repo</a>}
                {proj.demoUrl && <a href={proj.demoUrl} target="_blank" rel="noopener noreferrer" className="text-xs text-primary underline">Demo</a>}
              </div>
            </div>
          )) || <p className="text-xs text-muted">Chưa có dự án nào được chọn</p>}
        </div>
      );
    case "CERTIFICATES":
      return (
        <div className="space-y-3">
          {(data as CertificatePreview[])?.map((cert, idx) => (
            <div key={idx} className="border-l-2 border-border pl-3 space-y-1">
              <p className="font-medium text-sm">{cert.name}</p>
              <p className="text-xs text-muted">{cert.issuer} | {cert.issuedAt} {cert.expiresAt ? ` - ${cert.expiresAt}` : ""}</p>
            </div>
          )) || <p className="text-xs text-muted">Chưa có chứng chỉ nào được chọn</p>}
        </div>
      );
    case "SKILLS":
      return (
        <div className="flex flex-wrap gap-2">
          {(data as SkillPreview[])?.map((skill, idx) => {
            const isVerified = skill.verifiedScore != null;
            return (
              <Badge key={idx} variant={isVerified ? "verified" : "outline"} size="sm" className="gap-1">
                {skill.skillName}
                <span className="text-xs">{skill.level}</span>
                <span className="text-xs ml-1 px-1.5 rounded bg-white/30">
                  {isVerified ? "Đã xác thực" : "Tự khai"}
                </span>
              </Badge>
            );
          }) || <p className="text-xs text-muted">Chưa có kỹ năng nào được chọn</p>}
        </div>
      );
    case "INTERNSHIP":
      return (
        <div className="space-y-3">
          {(data as InternshipPreview[])?.map((intern, idx) => (
            <div key={idx} className="border-l-2 border-border pl-3 space-y-1">
              <p className="font-medium text-sm">{intern.batchName || intern.topicName || "Thực tập"}</p>
              {intern.topicName && <p className="text-xs text-muted">Đề tài: {intern.topicName}</p>}
              {intern.groupName && <p className="text-xs text-muted">Nhóm: {intern.groupName}</p>}
              {intern.startDate && intern.endDate && <p className="text-xs text-muted">{intern.startDate} - {intern.endDate}</p>}
              {intern.finalScore && <p className="text-xs text-muted">Điểm: {intern.finalScore}</p>}
              {intern.tasks && intern.tasks.length > 0 && (
                <div className="mt-1 space-y-1 ml-2 border-l border-border/50 pl-2">
                  {intern.tasks.map((task, tIdx) => (
                    <div key={tIdx} className="text-xs text-muted">
                      {task.title} {task.acceptedScore && `(${task.acceptedScore})`}
                    </div>
                  ))}
                </div>
              )}
            </div>
          )) || <p className="text-xs text-muted">Chưa có thực tập nào được chọn</p>}
        </div>
      );
    default:
      return <p className="text-xs text-muted">Loại section không được hỗ trợ</p>;
  }
}

export function CandidateCVPage() {
  const { user } = useAuthStore();
  const queryClient = useQueryClient();

  const [activeTab, setActiveTab] = useState<"list" | "editor" | "preview">("list");
  const [editingCV, setEditingCV] = useState<CV | null>(null);
  const [editingSection, setEditingSection] = useState<CVSectionDto | null>(null);
  const [aiDraftTarget, setAiDraftTarget] = useState<{
    cvId: string;
    section: "SUMMARY" | "PROJECT";
    sectionTitle: string;
    projectId?: string | null;
    currentText: string;
  } | null>(null);
  const [selectedCVForPreview, setSelectedCVForPreview] = useState<CV | null>(null);
  const [cvForm, setCvForm] = useState<CreateCVRequest & { isPublic?: boolean }>({ title: "", targetPosition: "", template: "RIKKEI_STANDARD", isPublic: false });
  const [sectionForm, setSectionForm] = useState<UpdateCVSectionRequest>({
    sectionType: "SUMMARY",
    itemIds: [],
    included: true,
    sortOrder: 0,
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [isTargetPositionOpen, setIsTargetPositionOpen] = useState(false);
  const targetPositionRef = useRef<HTMLDivElement>(null);
  const [addingSectionForCV, setAddingSectionForCV] = useState<CV | null>(null);
  const isPublicDebounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const cvFormDebounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const sectionFormDebounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (targetPositionRef.current && !targetPositionRef.current.contains(event.target as Node)) {
        setIsTargetPositionOpen(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);
  const [sectionErrors, setSectionErrors] = useState<Record<string, string>>({});
  const [generatingPDF, setGeneratingPDF] = useState<{ cvId: string } | null>(null);
  const [copiedPublicUrl, setCopiedPublicUrl] = useState<string | null>(null);
  const [deleteCVConfirm, setDeleteCVConfirm] = useState<{ cv: CV | null; isOpen: boolean }>({ cv: null, isOpen: false });
  const [deleteSectionConfirm, setDeleteSectionConfirm] = useState<{ cvId: string; sectionType: SectionType | null; isOpen: boolean }>({ cvId: "", sectionType: null, isOpen: false });

  // DnD sensors - must be at top level (Rules of Hooks)
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 8 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates })
  );

  // Fetch CVs
  const {
    data: cvsData,
    isLoading: cvsLoading,
    error: cvsError,
    refetch: refetchCVs,
  } = useQuery({
    queryKey: candidateKeys.profile.cvs.list(user?.id),
    queryFn: () => getMyCVs(),
    enabled: Boolean(user?.id),
    staleTime: 5 * 60 * 1000,
  });

  const cvs = cvsData?.data ?? [];

  // Preview query - fetch for both editor and preview tabs
  const {
    data: previewQueryData,
    refetch: refetchPreview,
  } = useQuery({
    queryKey: (editingCV || selectedCVForPreview) ? candidateKeys.profile.cvs.preview((editingCV || selectedCVForPreview!).id) : [],
    queryFn: () => getCVPreview((editingCV || selectedCVForPreview!).id),
    enabled: Boolean((editingCV || selectedCVForPreview) && (activeTab === "editor" || activeTab === "preview")),
    staleTime: 30 * 1000,
  });

  // Profile data queries for section editor and preview (fetch live data from profile tables)
  const { data: profileData } = useQuery({
    queryKey: candidateKeys.profile.detail(user?.id),
    queryFn: () => profileApi.getMyProfile(),
    enabled: Boolean(user?.id && (activeTab === "editor" || activeTab === "preview")),
    staleTime: 5 * 60 * 1000,
  });

  // Eligible job positions (DISTINCT) for targetPosition dropdown
  const accessToken = useAuthStore((state) => state.accessToken);

  interface EligibleJobItem {
    id?: string;
    position?: string;
    title?: string;
    level?: string;
    requiredSkills?: string[];
  }

  const { data: eligibleJobsData, isError: eligibleJobsError } = useQuery({
    queryKey: ["cv-eligible-positions"],
    queryFn: async () => {
      const res = await api.get<{ items?: EligibleJobItem[] }>("/jobs", {
        params: { page: 0, size: 200 },
      });
      const data = res.data as unknown;
      if (data && typeof data === "object" && "items" in data && Array.isArray((data as { items: EligibleJobItem[] }).items)) {
        return (data as { items: EligibleJobItem[] }).items;
      }
      return Array.isArray(data) ? (data as EligibleJobItem[]) : [];
    },
    enabled: activeTab === "editor",
    staleTime: 5 * 60 * 1000,
    retry: false,
  });

  const { data: aiRecommendationsData } = useQuery({
    queryKey: ["cv-target-position-recommendations", user?.id],
    queryFn: ({ signal }) => {
      if (!accessToken) return Promise.resolve([]);
      return fetchRecommendations(50, accessToken, signal).catch(() => []);
    },
    enabled: Boolean(user?.id && accessToken && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
    retry: false,
  });

  const buildDefaultCVTitle = () => {
    const fullName = (profileData?.data?.fullName || user?.fullName || "").trim();
    const headline = (profileData?.data?.headline || "").trim();
    if (fullName && headline) {
      return `CV ${fullName} - ${headline}`.slice(0, 200);
    }
    if (fullName) {
      return `CV ${fullName}`.slice(0, 200);
    }
    return "";
  };

  useEffect(() => {
    if (activeTab === "editor" && !editingCV && !cvForm.title) {
      const defaultTitle = buildDefaultCVTitle();
      if (defaultTitle) {
        setCvForm((prev) => (prev.title ? prev : { ...prev, title: defaultTitle }));
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeTab, editingCV, profileData?.data?.fullName, profileData?.data?.headline]);

  const { data: educationsData } = useQuery({
    queryKey: candidateKeys.profile.educations(user?.id),
    queryFn: () => profileApi.getEducations(),
    enabled: Boolean(user?.id && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
  });

  const { data: certificatesData } = useQuery({
    queryKey: candidateKeys.profile.certificates(user?.id),
    queryFn: () => profileApi.getCertificates(),
    enabled: Boolean(user?.id && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
  });

  const { data: portfolioData } = useQuery({
    queryKey: candidateKeys.profile.portfolio(user?.id),
    queryFn: () => profileApi.getMyPortfolio(),
    enabled: Boolean(user?.id && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
  });

  const { data: internshipsData } = useQuery({
    queryKey: candidateKeys.profile.internships(user?.id),
    queryFn: async (): Promise<{ success: boolean; data: any[] }> => {
      if (!user?.id) return { success: true, data: [] };
      try {
        return await profileApi.getUserInternships(user.id);
      } catch {
        return { success: true, data: [] };
      }
    },
    enabled: Boolean(user?.id && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
    retry: false,
  });

  const { data: skillsData } = useQuery({
    queryKey: candidateKeys.skills.byUser(user?.id),
    queryFn: () => profileApi.getMySkills(),
    enabled: Boolean(user?.id && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
  });

  const distinctTargetPositions = useMemo(() => {
    const aiScoreByJobId = new Map<string, number>();
    for (const rec of aiRecommendationsData ?? []) {
      if (rec.jobId && typeof rec.score === "number") {
        aiScoreByJobId.set(rec.jobId, rec.score);
      }
    }

    const verifiedTokens: string[] = [];
    const selfTokens: string[] = [];
    for (const sk of skillsData?.data ?? []) {
      const name = sk.skillName?.trim().toLowerCase();
      const code = sk.skillCode?.trim().toLowerCase();
      const target = sk.verifiedScore != null ? verifiedTokens : selfTokens;
      if (name) target.push(name);
      if (code && code !== name) target.push(code);
    }

    const profileTokens = new Set<string>();
    const addTokens = (text?: string | null) => {
      if (!text) return;
      for (const tk of text.toLowerCase().split(/[\s,;/|()\-]+/)) {
        if (tk.length >= 2) profileTokens.add(tk);
      }
    };
    addTokens(profileData?.data?.headline);
    for (const proj of portfolioData?.data ?? []) {
      addTokens(proj.name);
      addTokens(proj.role);
      addTokens(proj.techStack);
    }

    const hasInternship = (internshipsData?.data?.length ?? 0) > 0;
    const levelBonus: Record<string, number> = hasInternship
      ? { JUNIOR: 3, FRESHER: 2, MIDDLE: 1, INTERN: 0, SENIOR: 0 }
      : { INTERN: 3, FRESHER: 2, JUNIOR: 1, MIDDLE: 0, SENIOR: 0 };

    const scoreJob = (job: EligibleJobItem): number => {
      let score = 0;
      if (job.id && aiScoreByJobId.has(job.id)) {
        score += 1000 + (aiScoreByJobId.get(job.id) ?? 0);
      }
      const haystack = `${job.position || ""} ${job.title || ""} ${(job.requiredSkills ?? []).join(" ")}`.toLowerCase();
      for (const tk of verifiedTokens) {
        if (haystack.includes(tk)) score += 15;
      }
      for (const tk of selfTokens) {
        if (haystack.includes(tk)) score += 8;
      }
      for (const tk of profileTokens) {
        if (haystack.includes(tk)) score += 4;
      }
      const lvl = job.level?.trim().toUpperCase() || "";
      score += levelBonus[lvl] ?? 0;
      return score;
    };

    const formatTargetPositionLabel = (job: EligibleJobItem) => {
      const base = (job.position || job.title || "").trim();
      if (!base) return "";
      const lvl = job.level?.trim().toUpperCase();
      if (!lvl || base.toUpperCase().includes(lvl)) return base;
      return `${base} (${lvl})`;
    };

    const bestByKey = new Map<string, { label: string; score: number }>();
    for (const job of eligibleJobsData ?? []) {
      const label = formatTargetPositionLabel(job);
      if (!label) continue;
      const key = label.toLowerCase();
      const score = scoreJob(job);
      const existing = bestByKey.get(key);
      if (!existing || score > existing.score) {
        bestByKey.set(key, { label, score });
      }
    }

    const sorted = Array.from(bestByKey.values())
      .sort((a, b) => (b.score !== a.score ? b.score - a.score : a.label.localeCompare(b.label, "vi")))
      .map((item) => item.label);

    const savedVal = editingCV?.targetPosition?.trim();
    if (savedVal && !bestByKey.has(savedVal.toLowerCase())) {
      sorted.unshift(savedVal);
    }
    return sorted;
  }, [
    eligibleJobsData,
    aiRecommendationsData,
    skillsData?.data,
    profileData?.data?.headline,
    portfolioData?.data,
    internshipsData?.data,
    editingCV?.targetPosition,
  ]);

  
  const filteredTargetPositions = useMemo(() => {
    const query = (cvForm.targetPosition || "").trim().toLowerCase();
    if (!query) return distinctTargetPositions;
    return distinctTargetPositions.filter((pos) => pos.toLowerCase().includes(query));
  }, [distinctTargetPositions, cvForm.targetPosition]);

  // Mutations
  const createCVMutation = useMutation({
    mutationFn: (data: CreateCVRequest) => createCV(data),
    onSuccess: (response) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (response.data && activeTab === "editor") {
        setEditingCV(response.data);
        setCvForm({ title: response.data.title, targetPosition: response.data.targetPosition || "", template: response.data.template || "RIKKEI_STANDARD" });
        refetchPreview();
      } else {
        closeCVModal();
      }
    },
    onError: (error: { response?: { data?: { message?: string; statusCode?: number }; status?: number } }) => {
      const statusCode = error?.response?.status ?? error?.response?.data?.statusCode;
      const message = error?.response?.data?.message || "Tạo CV thất bại";
      if (statusCode === 409) {
        toast.error(message); // "Tối đa 5 CV"
      } else {
        setErrors({ form: message });
      }
    },
  });

  const updateCVMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: UpdateCVRequest }) => updateCV(cvId, data),
    onSuccess: (response: { success: boolean; data: CV; message: string; statusCode: number; timestamp: string }) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (activeTab === "editor" && response.data) {
        setEditingCV(prev => prev ? { ...prev, ...response.data } : null);
        refetchPreview();
        closeCVModal(); // Return to list view after successful update
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      setErrors({ form: error?.response?.data?.message || "Cập nhật CV thất bại" });
    },
  });

  const quickUpdateTargetPositionMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: UpdateCVRequest }) => updateCV(cvId, data),
    onSuccess: (response) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (response.data) {
        setEditingCV(prev => prev ? { ...prev, ...response.data } : null);
        refetchPreview();
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      setErrors(prev => ({
        ...prev,
        targetPosition: error?.response?.data?.message || "Cập nhật vị trí mục tiêu thất bại",
      }));
    },
  });

  // Debounced update for isPublic field
  const updateIsPublicMutation = useMutation({
    mutationFn: ({ cvId, isPublic }: { cvId: string; isPublic: boolean }) =>
      updateCV(cvId, { isPublic }),
    onSuccess: (response) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (response.data) {
        setEditingCV(prev => prev ? { ...prev, ...response.data } : null);
        refetchPreview();
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Cập nhật trạng thái công khai thất bại");
    },
  });

  const deleteCVMutation = useMutation({
    mutationFn: (cvId: string) => deleteCV(cvId),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Xóa CV thất bại");
    },
  });

  const upsertSectionMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: UpdateCVSectionRequest; keepOpen?: boolean }) => upsertCVSection(cvId, data),
    onSuccess: (response, variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (activeTab === "editor" && editingCV && response.data) {
        // Update the section in editingCV
        setEditingCV(prev => {
          if (!prev) return null;
          const sections = prev.sections || [];
          const existingIndex = sections.findIndex(s => s.sectionType === response.data?.sectionType);
          const newSection = response.data!;
          if (existingIndex >= 0) {
            const newSections = [...sections];
            newSections[existingIndex] = newSection;
            return { ...prev, sections: newSections };
          } else {
            return { ...prev, sections: [...sections, newSection] };
          }
        });
        refetchPreview();
      }
      // Only close modal if not toggling items (keepOpen = true means don't close)
      if (editingSection && !variables.keepOpen) {
        closeSectionModal();
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      setSectionErrors({ form: error?.response?.data?.message || "Cập nhật section thất bại" });
    },
  });

  const deleteSectionMutation = useMutation({
    mutationFn: ({ cvId, sectionType }: { cvId: string; sectionType: SectionType }) => deleteCVSection(cvId, sectionType),
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (activeTab === "editor" && editingCV) {
        setEditingCV(prev => {
          if (!prev) return null;
          return { ...prev, sections: (prev.sections || []).filter(s => s.sectionType !== variables.sectionType) };
        });
        refetchPreview();
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      setSectionErrors({ form: error?.response?.data?.message || "Xóa section thất bại" });
    },
  });

  const generatePDFMutation = useMutation({
    mutationFn: (cvId: string) => generateCVPDF(cvId),
    onSuccess: (res: ApiResponse<GeneratePDFResponse>, cvId) => {
      setGeneratingPDF(null);
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (res.data?.pdfUrl) {
        // Trigger authenticated download instead of window.open (which bypasses JWT)
        downloadPrivatePdfMutation.mutate(cvId);
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      setGeneratingPDF(null);
      toast.error(error?.response?.data?.message || "Tạo PDF thất bại");
    },
  });

  const copyPublicUrlMutation = useMutation({
    mutationFn: async (url: string) => {
      await navigator.clipboard.writeText(url);
      return url;
    },
    onSuccess: (url) => {
      setCopiedPublicUrl(url);
      setTimeout(() => setCopiedPublicUrl(null), 2000);
    },
  });

  const downloadPublicPdfMutation = useMutation({
    mutationFn: (publicToken: string) => downloadPublicPdf(publicToken),
    onSuccess: (response, publicToken) => {
      const blob = response.data;
      if (blob) {
        const url = window.URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `CV-${publicToken}.pdf`;
        document.body.appendChild(a);
        a.click();
        window.URL.revokeObjectURL(url);
        document.body.removeChild(a);
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Tải PDF thất bại");
    },
  });

  const downloadPrivatePdfMutation = useMutation({
    mutationFn: (cvId: string) => downloadPrivatePdf(cvId),
    onSuccess: (response, cvId) => {
      const blob = response.data;
      if (blob) {
        const url = window.URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `CV-${cvId}.pdf`;
        document.body.appendChild(a);
        a.click();
        window.URL.revokeObjectURL(url);
        document.body.removeChild(a);
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Tải PDF thất bại");
    },
  });

  const reorderCVSectionsMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: ReorderCVSectionsRequest }) =>
      reorderCVSections(cvId, data),
    onMutate: async ({ cvId, data }) => {
      // Optimistic update for editingCV
      if (editingCV?.id === cvId) {
        const newSections = (editingCV.sections || []).map(s => ({
          ...s,
          sortOrder: data.sectionIds.indexOf(s.id),
        }));
        setEditingCV(prev => prev ? { ...prev, sections: newSections } : null);
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }, _v, _ctx) => {
      toast.error(error?.response?.data?.message ?? "Sắp xếp lại thất bại");
      // Invalidate to refetch correct order
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      refetchPreview();
    },
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      refetchPreview();
    },
  });

  // Handlers
  const closeCVModal = () => {
    setEditingCV(null);
    setCvForm({ title: "", targetPosition: "", template: "RIKKEI_STANDARD", isPublic: false });
    setErrors({});
    setActiveTab("list");
  };

  const closeSectionModal = () => {
    setEditingSection(null);
    setSectionForm({
      sectionType: "SUMMARY",
      itemIds: [],
      included: true,
      sortOrder: 0,
    });
    setSectionErrors({});
  };

  const openCVModal = (cv?: CV) => {
    setErrors({});
    if (cv) {
      setEditingCV(cv);
      setCvForm({ title: cv.title, targetPosition: cv.targetPosition || "", template: cv.template || "RIKKEI_STANDARD", isPublic: cv.isPublic });
      // refetchPreview will be triggered by the query's enabled condition when editingCV changes
    } else {
      setEditingCV(null);
      setCvForm({ title: buildDefaultCVTitle(), targetPosition: "", template: "RIKKEI_STANDARD", isPublic: false });
    }
    setActiveTab("editor");
  };

  // Debounced auto-save for CV form (title, targetPosition)
  const autoSaveCVForm = (field: "title" | "targetPosition", value: string) => {
    if (!editingCV?.id) return;

    if (cvFormDebounceRef.current) {
      clearTimeout(cvFormDebounceRef.current);
    }

    cvFormDebounceRef.current = setTimeout(() => {
      const nextErrors: Record<string, string> = {};

      // Validate title
      const title = field === "title" ? value : cvForm.title;
      if (!title.trim()) nextErrors.title = "Tiêu đề CV không được để trống";
      if (title.length > 200) nextErrors.title = "Tiêu đề tối đa 200 ký tự";

      // Validate targetPosition
      const targetPosition = (field === "targetPosition" ? value : cvForm.targetPosition) || "";
      const hasValidPositions = !eligibleJobsError && (eligibleJobsData?.length ?? 0) > 0;
      const matchedPosition = distinctTargetPositions.find(
        (pos) => pos.toLowerCase() === targetPosition.trim().toLowerCase(),
      );
      if (hasValidPositions && !matchedPosition && targetPosition.trim()) {
        nextErrors.targetPosition = "Vui lòng chọn một vị trí hợp lệ có trong danh sách";
      }
      if (targetPosition.length > 200) nextErrors.targetPosition = "Vị trí mục tiêu tối đa 200 ký tự";

      setErrors(nextErrors);
      if (Object.keys(nextErrors).length > 0) return;

      const payload = { ...cvForm, [field]: value, targetPosition: matchedPosition || targetPosition };
      updateCVMutation.mutate({ cvId: editingCV.id, data: payload });
    }, 800);
  };

  const handleDeleteCV = (cv: CV) => {
    setDeleteCVConfirm({ cv, isOpen: true });
  };

  const handleConfirmDeleteCV = () => {
    if (deleteCVConfirm.cv) {
      deleteCVMutation.mutate(deleteCVConfirm.cv.id);
    }
    setDeleteCVConfirm({ cv: null, isOpen: false });
  };

  const openSectionModal = (section?: CVSectionDto, cv?: CV) => {
    setSectionErrors({});
    if (cv) {
      setEditingCV(cv);
      setActiveTab("editor");
    }
    if (section) {
      // Editing existing section - open editor directly
      setEditingSection(section);
      setSectionForm({
        sectionType: section.sectionType,
        itemIds: section.itemIds || [],
        included: section.included,
        sortOrder: section.sortOrder,
      });
    } else {
      // Adding new section - show section type selection
      if (cv) {
        setAddingSectionForCV(cv);
      } else if (editingCV) {
        // Called from editor view without cv parameter
        setAddingSectionForCV(editingCV);
      }
    }
  };

  const handleSelectSectionType = (sectionType: SectionType) => {
    setAddingSectionForCV(null);
    const cv = editingCV;
    if (!cv) return;

    const existingSections = cv.sections || [];
    const nextOrder = existingSections.length > 0 ? Math.max(...existingSections.map(s => s.sortOrder)) + 1 : 0;
    setEditingSection({ sectionType } as CVSectionDto);
    setSectionForm({
      sectionType,
      itemIds: [],
      included: true,
      sortOrder: nextOrder,
    });
  };

  const closeSectionTypeSelection = () => {
    setAddingSectionForCV(null);
  };

  // Debounced auto-save for section form (sectionType, included, itemIds, sortOrder)
  const autoSaveSectionForm = (field: keyof UpdateCVSectionRequest, value: any) => {
    if (!editingCV?.id) return;

    if (sectionFormDebounceRef.current) {
      clearTimeout(sectionFormDebounceRef.current);
    }

    sectionFormDebounceRef.current = setTimeout(() => {
      const nextErrors: Record<string, string> = {};
      if (!sectionForm.sectionType) nextErrors.sectionType = "Loại section không được để trống";
      setSectionErrors(nextErrors);
      if (Object.keys(nextErrors).length > 0) return;

      const updatedForm = { ...sectionForm, [field]: value };
      upsertSectionMutation.mutate({ cvId: editingCV.id, data: updatedForm });
    }, 800);
  };

  const handleDeleteSection = (cvId: string, sectionType: SectionType) => {
    setDeleteSectionConfirm({ cvId, sectionType, isOpen: true });
  };

  const handleToggleSectionIncluded = (_cvId: string, sectionId: string, included: boolean) => {
    if (!editingCV?.id) return;
    // Use upsertSectionMutation to toggle included status
    upsertSectionMutation.mutate({
      cvId: editingCV.id,
      data: {
        sectionType: editingCV.sections?.find(s => s.id === sectionId)?.sectionType || "SUMMARY",
        included,
        sortOrder: editingCV.sections?.find(s => s.id === sectionId)?.sortOrder || 0,
      },
    });
  };

  const handleConfirmDeleteSection = () => {
    if (deleteSectionConfirm.sectionType) {
      deleteSectionMutation.mutate({ cvId: deleteSectionConfirm.cvId, sectionType: deleteSectionConfirm.sectionType });
    }
    setDeleteSectionConfirm({ cvId: "", sectionType: null, isOpen: false });
  };

  const handleGeneratePDF = (cvId: string) => {
    setGeneratingPDF({ cvId });
    generatePDFMutation.mutate(cvId);
  };

  const handlePreviewCV = (cv: CV) => {
    setSelectedCVForPreview(cv);
    setActiveTab("preview");
  };

  const closePreview = () => {
    setSelectedCVForPreview(null);
    setActiveTab("list");
  };

  const handleCopyPublicUrl = (publicUrl: string) => {
    copyPublicUrlMutation.mutate(publicUrl);
  };

  const handleDownloadPublicPdf = (publicToken: string) => {
    downloadPublicPdfMutation.mutate(publicToken);
  };

  // Get available items for a section type from profile data queries
  const getAvailableItems = (sectionType: SectionType) => {
    switch (sectionType) {
      case "SUMMARY":
        return profileData?.data ? [{ ...profileData.data, id: "summary" }] : [];
      case "EDUCATION":
        return educationsData?.data ?? [];
      case "CERTIFICATES":
        return certificatesData?.data ?? [];
      case "PROJECTS":
        return portfolioData?.data ?? [];
      case "INTERNSHIP":
        return internshipsData?.data ?? [];
      case "SKILLS":
        return skillsData?.data ?? [];
      default:
        return [];
    }
  };

  // Check if item is selected in section
  const isItemSelected = (sectionType: SectionType, itemId: string) => {
    const section = editingCV?.sections?.find(s => s.sectionType === sectionType);
    return section?.itemIds?.includes(itemId) ?? false;
  };

  // Toggle item selection
  const toggleItemSelection = (sectionType: SectionType, itemId: string) => {
    if (!editingCV) return;
    const section = editingCV.sections?.find(s => s.sectionType === sectionType);
    const currentItemIds = section?.itemIds || [];
    const newItemIds = currentItemIds.includes(itemId)
      ? currentItemIds.filter(id => id !== itemId)
      : [...currentItemIds, itemId];

    // Update local form state so it stays in sync
    setSectionForm(prev => ({ ...prev, itemIds: newItemIds }));

    // Debounced auto-save for item selection
    if (sectionFormDebounceRef.current) {
      clearTimeout(sectionFormDebounceRef.current);
    }
    sectionFormDebounceRef.current = setTimeout(() => {
      const nextErrors: Record<string, string> = {};
      if (!sectionForm.sectionType) nextErrors.sectionType = "Loại section không được để trống";
      setSectionErrors(nextErrors);
      if (Object.keys(nextErrors).length > 0) return;

      upsertSectionMutation.mutate({
        cvId: editingCV.id,
        data: {
          ...sectionForm,
          itemIds: newItemIds,
        },
        keepOpen: true,
      });
    }, 800);
  };

  // Get display name for item
  const getItemDisplayName = (sectionType: SectionType, item: any): string => {
    switch (sectionType) {
      case "EDUCATION":
        return item.school;
      case "PROJECTS":
        return item.name;
      case "CERTIFICATES":
        return item.name;
      case "SKILLS":
        return item.skillName;
      case "INTERNSHIP":
        return item.batchName || item.topicName || "Thực tập";
      default:
        return item.name || item.title || "Không tên";
    }
  };

  // Get display subtitle for item
  const getItemSubtitle = (sectionType: SectionType, item: any): string => {
    switch (sectionType) {
      case "EDUCATION":
        return `${item.major} | ${item.fromDate} - ${item.toDate || "Hiện tại"}`;
      case "PROJECTS":
        return `${item.role || "Thành viên"} | ${item.techStack || "N/A"}`;
      case "CERTIFICATES":
        return `${item.issuer} | ${item.issuedAt}`;
      case "SKILLS":
        return `${item.level} • ${item.verifiedScore != null ? "Đã xác thực" : "Tự khai"}`;
      case "INTERNSHIP":
        return `${item.topicName || ""} ${item.groupName ? `| ${item.groupName}` : ""}`;
      default:
        return "";
    }
  };

  // Render
  if (cvsLoading) {
    return (
      <div className="flex items-center justify-center min-h-[400px]">
        <Loader2 className="h-8 w-8 animate-spin text-primary" />
      </div>
    );
  }

  if (cvsError && !cvsData?.data) {
    return (
      <div className="text-center py-12 p-6 rounded-2xl border border-dashed border-border bg-surface max-w-md mx-auto my-12 shadow-xs">
        <AlertCircle className="h-12 w-12 text-rose-500 mx-auto mb-3" />
        <h3 className="text-base font-bold text-foreground">Không thể tải danh sách CV</h3>
        <Button variant="outline" size="sm" onClick={() => refetchCVs()} leftIcon={<Loader2 className="h-4 w-4" />} className="gap-2">
          Thử lại
        </Button>
      </div>
    );
  }

  const publicBaseUrl = window.location.origin;

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 rounded-xl bg-primary/10">
            <FileText className="h-6 w-6 text-primary" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-foreground">CV của tôi</h2>
            <p className="text-sm text-muted mt-0.5">
              Tạo và quản lý CV, xuất PDF với mã QR để chia sẻ dễ dàng
            </p>
          </div>
        </div>
        <Button
          size="sm"
          variant="primary"
          onClick={() => openCVModal()}
          leftIcon={<Plus className="h-4 w-4" />}
          className="gap-2"
          disabled={cvs.length >= 5}
        >
          <span className="hidden sm:inline">Tạo CV mới</span>
          <span className="sm:hidden">Tạo</span>
        </Button>
      </div>

      {cvs.length > 0 && (
        <div className="flex flex-wrap items-center gap-4 text-sm text-muted bg-slate-50 rounded-lg p-4">
          <span className="flex items-center gap-1">
            <FileText className="h-4 w-4" />
            <strong className="text-foreground">{cvs.length}</strong> / 5 CV
          </span>
          {cvs.length >= 5 && (
            <Badge variant="warning" size="sm">Đã đạt tối đa</Badge>
          )}
        </div>
      )}

      {/* List View */}
      {activeTab === "list" && (
        <div className="space-y-4">
          {cvsError && !cvsData?.data ? null : cvs.length === 0 ? (
            <Card className="border-dashed border-primary/20 bg-primary/5">
              <CardContent className="py-16 text-center">
                <div className="mx-auto mb-4 p-4 rounded-full bg-primary/10 w-20 h-20 flex items-center justify-center">
                  <FileText className="h-10 w-10 text-primary" />
                </div>
                <h3 className="text-lg font-semibold text-foreground mb-2">Chưa có CV nào</h3>
                <p className="text-muted text-sm mb-6 max-w-sm mx-auto">
                  Hãy tạo CV đầu tiên để bắt đầu xây dựng hồ sơ xin việc chuyên nghiệp
                </p>
                <Button
                  variant="primary"
                  onClick={() => openCVModal()}
                  leftIcon={<Plus className="h-4 w-4" />}
                  size="lg"
                  className="gap-2"
                  disabled={cvs.length >= 5}
                >
                  Tạo CV đầu tiên
                </Button>
              </CardContent>
            </Card>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
              {cvs.map((cv: CV, index: number) => (
                <Card
                  key={cv.id}
                  hoverable
                  className="h-full flex flex-col relative overflow-hidden transition-all duration-300 group"
                  style={{ animationDelay: `${index * 50}ms` }}
                >
                  <CardContent className="p-5 flex flex-1 flex-col gap-3">
                    <div className="flex items-start justify-between gap-2">
                      <h4 className="font-semibold text-foreground truncate min-w-0 group-hover:text-primary transition-colors"
                          title={cv.title}>
                        {cv.title}
                      </h4>
                      <div className="flex items-center gap-1 shrink-0">
                        {cv.isPublic ? (
                          <Badge variant="verified" size="sm" showIcon className="gap-1 whitespace-nowrap">
                            <Eye className="h-2.5 w-2.5" />
                            Công khai
                          </Badge>
                        ) : (
                          <Badge variant="outline" size="sm" showIcon className="gap-1 whitespace-nowrap">
                            <Eye className="h-2.5 w-2.5" />
                            Riêng tư
                          </Badge>
                        )}
                      </div>
                    </div>

                    {cv.targetPosition && (
                      <div className="flex items-center gap-2 text-xs text-muted">
                        <Target className="h-3.5 w-3.5" />
                        <span className="truncate max-w-[200px]">{cv.targetPosition}</span>
                      </div>
                    )}

                    <div className="flex items-center gap-4 text-xs text-muted">
                      <span className="flex items-center gap-1">
                        <FileText className="h-3.5 w-3.5" />
                        {cv.sections?.length || 0} phần
                      </span>
                      {cv.pdfUrl && (
                        <span className="flex items-center gap-1 text-emerald-600">
                          <Download className="h-3.5 w-3.5" />
                          Có PDF
                        </span>
                      )}
                    </div>

                    <div className="pt-2 border-t border-border flex flex-col gap-2">
                      <div className="flex flex-wrap gap-2">
                        <Button
                          variant="ghost"
                          size="sm"
                          className="flex-1 flex items-center justify-center gap-1"
                          onClick={() => openCVModal(cv)}
                          title="Chỉnh sửa CV"
                        >
                          <Edit2 className="h-4 w-4" />
                          <span className="hidden sm:inline">Sửa</span>
                        </Button>
                        <Button
                          variant="ghost"
                          size="sm"
                          className="flex-1 flex items-center justify-center gap-1"
                          onClick={() => handlePreviewCV(cv)}
                          title="Xem trước"
                        >
                          <Eye className="h-4 w-4" />
                          <span className="hidden sm:inline">Xem</span>
                        </Button>
                        <Button
                          variant="ghost"
                          size="sm"
                          className="flex-1 flex items-center justify-center gap-1"
                          onClick={() => handleGeneratePDF(cv.id)}
                          title="Tải PDF (tạo mới)"
                          isLoading={generatingPDF?.cvId === cv.id || downloadPrivatePdfMutation.isPending}
                        >
                          <Download className="h-4 w-4" />
                          <span className="hidden sm:inline">Tải PDF</span>
                        </Button>
                      </div>
                      <div className="flex flex-wrap gap-2">
                        {cv.isPublic && (
                          <Button
                            variant="outline"
                            size="sm"
                            className="flex-1 flex items-center justify-center gap-1"
                            onClick={() => handleCopyPublicUrl(`${publicBaseUrl}/p/${cv.publicToken}`)}
                            title="Sao chép link công khai"
                          >
                            <ExternalLink className="h-4 w-4" />
                            <span className="hidden sm:inline">Chia sẻ</span>
                            {copiedPublicUrl === `${publicBaseUrl}/p/${cv.publicToken}` && (
                              <Check className="h-4 w-4 text-emerald-500" />
                            )}
                          </Button>
                        )}
                        <Button
                          variant="danger"
                          size="sm"
                          className="flex-1 flex items-center justify-center gap-1"
                          onClick={() => handleDeleteCV(cv)}
                          title="Xóa CV"
                        >
                          <Trash2 className="h-4 w-4" />
                          <span className="hidden sm:inline">Xóa</span>
                        </Button>
                      </div>
                    </div>

                    {/* Sections preview - always show for all CVs */}
                    <div className="pt-2 border-t border-border">
                      <div className="flex items-center justify-between mb-2">
                        <span className="text-xs font-medium text-muted flex items-center gap-1">
                          <FileText className="h-3.5 w-3.5" />
                          Các phần
                        </span>
                        <Button
                          variant="outline"
                          size="sm"
                          leftIcon={<Plus className="h-3 w-3" />}
                          onClick={() => openSectionModal(undefined, cv)}
                          disabled={cv.sections && cv.sections.length >= 6}
                        >
                          Thêm phần
                        </Button>
                      </div>
                      {cv.sections && cv.sections.length > 0 ? (
                        <div className="space-y-2 max-h-60 overflow-y-auto">
                          {sortSections(cv.sections).map((section: CVSectionDto) => (
                            <div key={section.id} className="flex items-center justify-between p-2 bg-slate-50 rounded-lg text-xs">
                              <span className="flex items-center gap-1 truncate">
                                <Badge variant={section.included ? "default" : "outline"} size="sm" className="shrink-0">
                                  {getSectionLabel(section.sectionType)}
                                </Badge>
                                <span className="text-muted">#{section.sortOrder + 1}</span>
                                {!section.included && <span className="text-rose-500">(ẩn)</span>}
                              </span>
                              <div className="flex items-center gap-1 shrink-0">
                                <Button
                                  variant="ghost"
                                  size="sm"
                                  className="h-7 w-7"
                                  onClick={() => openSectionModal(section, cv)}
                                  title="Chỉnh sửa"
                                >
                                  <Edit2 className="h-3.5 w-3.5" />
                                </Button>
                                <Button
                                  variant="ghost"
                                  size="sm"
                                  className="h-7 w-7 text-rose-500 hover:bg-rose-50"
                                  onClick={() => handleDeleteSection(cv.id, section.sectionType)}
                                  title="Xóa"
                                >
                                  <Trash2 className="h-3.5 w-3.5" />
                                </Button>
                              </div>
                            </div>
                          ))}
                        </div>
                      ) : (
                        <p className="text-xs text-muted text-center py-4">Chưa có phần nào. Nhấn "Thêm phần" để bắt đầu.</p>
                      )}
                    </div>
                  </CardContent>
                </Card>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Editor View - 2 Column Layout */}
      {activeTab === "editor" && (
        <div className="space-y-6">
          {/* CV Info Form */}
          <Card className="!overflow-visible">
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <FileText className="h-5 w-5 text-primary" />
                <span>{editingCV ? "Chỉnh sửa CV" : "Tạo CV mới"}</span>
              </CardTitle>
              <CardDescription>Thông tin cơ bản của CV</CardDescription>
            </CardHeader>
            <CardContent>
              <div className="space-y-4">
                <div className="grid sm:grid-cols-2 gap-4">
                  <Input
                    label="Tiêu đề CV *"
                    value={cvForm.title}
                    onChange={(e) => {
                      const value = e.target.value;
                      setCvForm({ ...cvForm, title: value });
                      autoSaveCVForm("title", value);
                    }}
                    placeholder="Ví dụ: CV Nguyễn Văn A - Java Developer"
                    error={errors.title}
                    maxLength={200}
                  />
                  <div className="w-full space-y-1.5 relative" ref={targetPositionRef}>
                    <label className="block text-sm font-medium text-foreground">
                      Vị trí mục tiêu *
                    </label>
                    <div className="relative">
                      <input
                        type="text"
                        value={cvForm.targetPosition}
                        onFocus={() => setIsTargetPositionOpen(true)}
                        onChange={(event) => {
                          const value = event.target.value;
                          setCvForm({ ...cvForm, targetPosition: value });
                          setIsTargetPositionOpen(true);
                          autoSaveCVForm("targetPosition", value);
                        }}
                        placeholder="Nhập để tìm hoặc chọn vị trí mục tiêu..."
                        maxLength={200}
                        className={`w-full rounded-lg border bg-surface pl-3 pr-14 py-2 text-sm text-foreground outline-none focus:ring-2 ${
                          errors.targetPosition
                            ? "border-danger focus:border-danger focus:ring-danger/20"
                            : "border-border focus:border-primary focus:ring-primary/20"
                        }`}
                      />
                      <div className="absolute inset-y-0 right-2 flex items-center gap-1">
                        {cvForm.targetPosition && (
                          <button
                            type="button"
                            onClick={() => {
                              setCvForm({ ...cvForm, targetPosition: "" });
                              setIsTargetPositionOpen(true);
                            }}
                            className="p-1 text-muted hover:text-foreground rounded"
                            title="Xóa"
                          >
                            <X className="h-3.5 w-3.5" />
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => setIsTargetPositionOpen((prev) => !prev)}
                          className="p-1 text-muted hover:text-foreground rounded"
                          title="Mở danh sách vị trí"
                        >
                          <ChevronDown className={`h-4 w-4 transition-transform ${isTargetPositionOpen ? "rotate-180" : ""}`} />
                        </button>
                      </div>
                    </div>
                    {isTargetPositionOpen && (
                      <div className="absolute z-30 mt-1 w-full rounded-lg border border-border bg-surface shadow-lg max-h-56 overflow-y-auto py-1">
                        {filteredTargetPositions.length === 0 ? (
                          <div className="px-3 py-2 text-xs text-muted">
                            <p>Không tìm thấy vị trí phù hợp trong danh sách đang tuyển</p>
                            {!eligibleJobsError && (eligibleJobsData?.length ?? 0) > 0 ? null : (
                              <p className="mt-1">Nhập vị trí mục tiêu tùy ý bên trên</p>
                            )}
                          </div>
                        ) : (
                          filteredTargetPositions.map((pos) => {
                            const isSelected = pos.toLowerCase() === (cvForm.targetPosition || "").trim().toLowerCase();
                            return (
                              <button
                                key={pos}
                                type="button"
                                onClick={() => {
                                  setCvForm((prev) => ({ ...prev, targetPosition: pos }));
                                  setErrors((prev) => {
                                    if (!prev.targetPosition) return prev;
                                    const next = { ...prev };
                                    delete next.targetPosition;
                                    return next;
                                  });
                                  setIsTargetPositionOpen(false);
                                  if (editingCV?.id && pos !== (editingCV.targetPosition || "")) {
                                    setEditingCV((prev) => (prev ? { ...prev, targetPosition: pos } : null));
                                    quickUpdateTargetPositionMutation.mutate({
                                      cvId: editingCV.id,
                                      data: {
                                        title: cvForm.title.trim() || editingCV.title,
                                        targetPosition: pos,
                                        template: cvForm.template || editingCV.template || "RIKKEI_STANDARD",
                                        isPublic: cvForm.isPublic,
                                      },
                                    });
                                  }
                                }}
                                className={`w-full text-left px-3 py-2 text-sm transition-colors flex items-center justify-between ${
                                  isSelected
                                    ? "bg-primary/10 text-primary font-medium"
                                    : "text-foreground hover:bg-slate-100"
                                }`}
                              >
                                <span className="truncate">{pos}</span>
                                {isSelected && <Check className="h-3.5 w-3.5 shrink-0" />}
                              </button>
                            );
                          })
                        )}
                      </div>
                    )}
                    {errors.targetPosition && (
                      <p className="text-xs text-danger font-medium">{errors.targetPosition}</p>
                    )}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    id="isPublic"
                    checked={editingCV?.isPublic ?? cvForm.isPublic ?? false}
                    onChange={(e) => {
                      const checked = e.target.checked;
                      setCvForm(prev => ({ ...prev, isPublic: checked }));
                      if (editingCV) {
                        setEditingCV(prev => prev ? { ...prev, isPublic: checked } : null);
                        // Debounced auto-save for isPublic
                        if (isPublicDebounceRef.current) {
                          clearTimeout(isPublicDebounceRef.current);
                        }
                        isPublicDebounceRef.current = setTimeout(() => {
                          if (editingCV.id) {
                            updateIsPublicMutation.mutate({ cvId: editingCV.id, isPublic: checked });
                          }
                        }, 600);
                      }
                    }}
                    className="h-4 w-4 rounded border-border text-primary focus:ring-primary"
                  />
                  <label htmlFor="isPublic" className="text-sm text-foreground">
                    Hiển thị công khai
                  </label>
                </div>
                {errors.form && <p className="text-xs text-danger font-medium">{errors.form}</p>}
                <div className="flex justify-end gap-3 pt-2">
                  <Button type="button" variant="outline" onClick={closeCVModal} leftIcon={<X className="h-4 w-4" />}>
                    Hủy
                  </Button>
                  <span className="flex items-center text-xs text-muted self-center">
                    {createCVMutation.isPending || updateCVMutation.isPending ? (
                      <span className="flex items-center gap-1">
                        <Loader2 className="h-3.5 w-3.5 animate-spin" />
                        Đang lưu...
                      </span>
                    ) : (
                      "Tự động lưu khi thay đổi"
                    )}
                  </span>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* 2 Column Layout: Section Manager + Live Preview */}
          <div className="grid lg:grid-cols-12 gap-6">
            {/* Left Column: Section Manager (8 cols on lg) */}
            <div className="lg:col-span-8 space-y-6">
              {/* Section Editor Modal */}
              {editingSection && (
                <Card>
                  <CardHeader>
                    <CardTitle className="flex items-center gap-2">
                      <Settings className="h-5 w-5 text-primary" />
                      <span>{editingSection.id ? "Chỉnh sửa phần" : "Thêm phần mới"}</span>
                    </CardTitle>
                    <CardDescription>Chọn loại phần và các mục từ hồ sơ để đưa vào CV</CardDescription>
                  </CardHeader>
                  <CardContent>
                    <div className="space-y-4">
                      <div className="grid sm:grid-cols-2 gap-4">
                        <div className="w-full space-y-1.5">
                          <label className="block text-sm font-medium text-foreground">Loại phần *</label>
                          <select
                            value={sectionForm.sectionType}
                            onChange={(event) => {
                              const type = event.target.value as SectionType;
                              setSectionForm(prev => ({
                                ...prev,
                                sectionType: type,
                                itemIds: [], // Reset item selection when changing section type
                              }));
                              autoSaveSectionForm("sectionType", type);
                            }}
                            className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground outline-none focus:border-primary focus:ring-2 focus:ring-primary/20"
                          >
                            {SECTION_TYPES.map(({ type, label }: { type: SectionType; label: string }) => (
                              <option key={type} value={type}>{label}</option>
                            ))}
                          </select>
                        </div>
                      </div>

                      <div className="w-full space-y-1.5">
                        <label className="block text-sm font-medium text-foreground">Bao gồm trong CV</label>
                        <div className="flex items-center gap-2">
                          <input
                            type="checkbox"
                            id="included"
                            checked={sectionForm.included}
                            onChange={(e) => {
                              const checked = e.target.checked;
                              setSectionForm(prev => ({ ...prev, included: checked }));
                              autoSaveSectionForm("included", checked);
                            }}
                            className="h-4 w-4 rounded border-border text-primary focus:ring-primary"
                          />
                          <label htmlFor="included" className="text-sm text-foreground">
                            Hiển thị phần này trong CV (bỏ chọn để ẩn tạm thời)
                          </label>
                        </div>
                      </div>

                      {/* Item Selection - not shown for SUMMARY (only on/off toggle) */}
                      {sectionForm.sectionType !== "SUMMARY" && (
                        <div className="w-full space-y-1.5">
                          <label className="block text-sm font-medium text-foreground flex items-center justify-between">
                            Chọn mục từ hồ sơ
                            <span className="text-xs text-muted">
                              Dữ liệu lấy trực tiếp từ hồ sơ, cập nhật tự động khi xuất PDF
                            </span>
                          </label>
                          <div className="border border-border rounded-lg bg-surface max-h-64 overflow-y-auto p-2">
                            {(() => {
                              const availableItems = getAvailableItems(sectionForm.sectionType);
                              if (availableItems.length === 0) {
                                return (
                                  <p className="text-sm text-muted text-center py-8">
                                    Chưa có dữ liệu cho phần này. Hãy cập nhật hồ sơ cá nhân trước.
                                  </p>
                                );
                              }
                              return (
                                <div className="space-y-1">
                                  {availableItems.map((item: any) => {
                                    const itemId = item.id || item.skillId;
                                    const displayName = getItemDisplayName(sectionForm.sectionType, item);
                                    const subtitle = getItemSubtitle(sectionForm.sectionType, item);
                                    const selected = isItemSelected(sectionForm.sectionType, itemId);
                                    return (
                                      <label
                                        key={itemId}
                                        className="flex items-center gap-3 p-2 hover:bg-slate-100 rounded cursor-pointer transition-colors"
                                      >
                                        <input
                                          type="checkbox"
                                          checked={selected}
                                          onChange={() => toggleItemSelection(sectionForm.sectionType, itemId)}
                                          className="h-4 w-4 rounded border-border text-primary focus:ring-primary"
                                        />
                                        <div className="flex-1 min-w-0">
                                          <p className="text-sm font-medium text-foreground truncate">{displayName}</p>
                                          {subtitle && <p className="text-xs text-muted truncate">{subtitle}</p>}
                                        </div>
                                        {sectionForm.sectionType === "PROJECTS" && editingCV && (
                                          <Button
                                            type="button"
                                            variant="outline"
                                            size="sm"
                                            className="shrink-0 gap-1"
                                            leftIcon={<Sparkles className="h-3.5 w-3.5 text-primary" />}
                                            onClick={(e) => {
                                              e.preventDefault();
                                              e.stopPropagation();
                                              setAiDraftTarget({
                                                cvId: editingCV.id,
                                                section: "PROJECT",
                                                sectionTitle: `Dự án: ${item.name || displayName}`,
                                                projectId: item.id,
                                                currentText: item.description || "",
                                              });
                                            }}
                                          >
                                            AI viết giúp
                                          </Button>
                                        )}
                                        {sectionForm.sectionType === "SKILLS" && (item.verificationStatus || item.verifiedScore != null) && (
                                          <Badge
                                            variant={item.verifiedScore != null ? "verified" : "outline"}
                                            size="sm"
                                            className="shrink-0"
                                          >
                                            {item.verifiedScore != null ? "Đã xác thực" : "Tự khai"}
                                          </Badge>
                                        )}
                                      </label>
                                    );
                                  })}
                                </div>
                              );
                            })()}
                          </div>
                        </div>
                      )}

                      {sectionErrors.form && <p className="text-xs text-danger font-medium">{sectionErrors.form}</p>}
                      <div className="flex justify-end gap-3 pt-2">
                        <Button type="button" variant="outline" onClick={closeSectionModal} leftIcon={<X className="h-4 w-4" />}>
                          Hủy
                        </Button>
                        <span className="flex items-center text-xs text-muted self-center">
                          {upsertSectionMutation.isPending ? (
                            <span className="flex items-center gap-1">
                              <Loader2 className="h-3.5 w-3.5 animate-spin" />
                              Đang lưu...
                            </span>
                          ) : (
                            "Tự động lưu khi thay đổi"
                          )}
                        </span>
                      </div>
                    </div>
                  </CardContent>
                </Card>
              )}

              {/* Available Sections Grid with Drag and Drop */}
              {!editingSection && editingCV && (
                <Card>
                  <CardHeader>
                    <CardTitle className="flex items-center gap-2">
                      <FileText className="h-5 w-5 text-primary" />
                      <span>Quản lý các phần CV</span>
                    </CardTitle>
                    <CardDescription>Kéo thả để sắp xếp, click để chỉnh sửa từng phần</CardDescription>
                  </CardHeader>
                  <CardContent>
                    <DndContext
                      sensors={sensors}
                      collisionDetection={closestCenter}
                      onDragEnd={(event: DragEndEvent) => {
                        const { active, over } = event;
                        if (over && active.id !== over.id) {
                          // Get current section order from editingCV sorted by sortOrder
                          const currentSections = sortSections(editingCV?.sections || []);
                          const sectionIds = currentSections.map(s => s.id);
                          const newOrder = arrayMove(sectionIds,
                            sectionIds.indexOf(active.id as string),
                            sectionIds.indexOf(over.id as string)
                          );
                          reorderCVSectionsMutation.mutate({
                            cvId: editingCV!.id,
                            data: { sectionIds: newOrder }
                          });
                        }
                      }}
                    >
                      <SortableContext
                        items={sortSections(editingCV.sections).map(s => s.id)}
                        strategy={verticalListSortingStrategy}
                      >
                        <div className="space-y-3">
                          {sortSections(editingCV.sections).map((section) => (
                            <SortableSectionRow
                              key={section.id}
                              section={section}
                              editingCV={editingCV}
                              openSectionModal={openSectionModal}
                              handleDeleteSection={handleDeleteSection}
                              getAvailableItems={getAvailableItems}
                              setAiDraftTarget={setAiDraftTarget}
                              profileData={profileData}
                              portfolioData={portfolioData}
                              onToggleIncluded={handleToggleSectionIncluded}
                            />
                          ))}
                        </div>
                      </SortableContext>
                    </DndContext>
                    {editingCV && editingCV.sections && editingCV.sections.length < 6 && (
                      <div className="mt-4 pt-4 border-t border-border">
                        <Button
                          variant="outline"
                          className="w-full gap-2"
                          leftIcon={<Plus className="h-4 w-4" />}
                          onClick={() => openSectionModal(undefined, editingCV)}
                        >
                          Thêm phần mới
                        </Button>
                      </div>
                    )}
                    {editingCV?.sections && editingCV.sections.length >= 6 && (
                      <p className="text-xs text-muted text-center mt-4">CV tối đa 6 phần (mỗi loại một phần)</p>
                    )}
                  </CardContent>
                </Card>
              )}
            </div>

            {/* Right Column: Live Preview (4 cols on lg) */}
            <div className="lg:col-span-4">
              <A4Preview
                cv={editingCV}
                cvForm={cvForm}
                sections={previewQueryData?.data?.sections || []}
                publicBaseUrl={publicBaseUrl}
              />
            </div>
          </div>
        </div>
      )}

      {/* Preview View */}
      {activeTab === "preview" && selectedCVForPreview && (
        <div className="space-y-6">
          <div className="flex items-center justify-between">
            <Button variant="ghost" size="sm" onClick={closePreview} leftIcon={<ChevronLeft className="h-4 w-4" />}>
              Quay lại
            </Button>
            <h2 className="text-xl font-bold text-foreground">{selectedCVForPreview.title}</h2>
            <div className="flex items-center gap-2">
              <Badge variant={selectedCVForPreview.isPublic ? "verified" : "outline"} size="sm">
                {selectedCVForPreview.isPublic ? "Công khai" : "Riêng tư"}
              </Badge>
              <Button
                variant="outline"
                size="sm"
                leftIcon={<Download className="h-4 w-4" />}
                onClick={() => handleGeneratePDF(selectedCVForPreview.id)}
                isLoading={generatingPDF?.cvId === selectedCVForPreview.id || downloadPrivatePdfMutation.isPending}
                className="gap-2"
              >
                Tải PDF
              </Button>
            </div>
          </div>

          <Card className="bg-white">
            <CardContent className="p-8 max-w-3xl mx-auto">
              <div className="space-y-6">
                {previewQueryData?.data?.sections && previewQueryData.data.sections.length > 0 ? (
                  <div className="space-y-5">
                    {sortSections(previewQueryData.data.sections)
                      .filter((s) => s.included)
                      .map((sectionPreview) => renderPreviewSection(sectionPreview, {
                        onAiDraftTarget: setAiDraftTarget,
                        editingCV: selectedCVForPreview,
                        profileData: profileData?.data,
                      }))
                    }
                  </div>
                ) : (
                  <p className="text-muted text-center py-8">CV này chưa có section nào được bật</p>
                )}
              </div>
            </CardContent>
          </Card>

          {selectedCVForPreview.isPublic && (
            <Card className="bg-primary/5 border-primary/20">
              <CardContent className="p-4">
                <div className="flex items-center justify-between flex-wrap gap-4">
                  <div>
                    <p className="font-medium text-foreground">Link công khai CV</p>
                    <p className="text-sm text-muted truncate max-w-md">
                      {publicBaseUrl}/p/{selectedCVForPreview.publicToken}
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    <Button
                      variant="primary"
                      size="sm"
                      leftIcon={<Copy className="h-4 w-4" />}
                      onClick={() => handleCopyPublicUrl(`${publicBaseUrl}/p/${selectedCVForPreview.publicToken}`)}
                      className="gap-2"
                    >
                      {copiedPublicUrl === `${publicBaseUrl}/p/${selectedCVForPreview.publicToken}` ? "Đã sao chép" : "Sao chép link"}
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      leftIcon={<QrCode className="h-4 w-4" />}
                      onClick={() => window.open(`${publicBaseUrl}/p/${selectedCVForPreview.publicToken}`, "_blank")}
                      className="gap-2"
                    >
                      Xem công khai
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      leftIcon={<Download className="h-4 w-4" />}
                      onClick={() => handleDownloadPublicPdf(selectedCVForPreview.publicToken)}
                      className="gap-2"
                    >
                      Tải PDF
                    </Button>
                  </div>
                </div>
              </CardContent>
            </Card>
          )}
        </div>
      )}

      {aiDraftTarget && (
        <AIDraftCompareModal
          open={!!aiDraftTarget}
          cvId={aiDraftTarget.cvId}
          section={aiDraftTarget.section}
          sectionTitle={aiDraftTarget.sectionTitle}
          projectId={aiDraftTarget.projectId}
          projects={portfolioData?.data ?? []}
          targetPosition={cvForm.targetPosition || editingCV?.targetPosition}
          currentText={aiDraftTarget.currentText}
          onClose={() => setAiDraftTarget(null)}
          onAccepted={() => {
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.detail(user?.id) });
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.portfolio(user?.id) });
          }}
        />
      )}

      {/* Confirm Delete CV Dialog */}
      <ConfirmDialog
        isOpen={deleteCVConfirm.isOpen}
        onClose={() => setDeleteCVConfirm({ cv: null, isOpen: false })}
        onConfirm={handleConfirmDeleteCV}
        title="Xóa CV"
        description={deleteCVConfirm.cv
          ? `Bạn có chắc chắn muốn xóa CV "${deleteCVConfirm.cv.title}"? Hành động này không thể hoàn tác.`
          : "Bạn có chắc chắn muốn xóa CV này? Hành động này không thể hoàn tác."}
        confirmText="Xóa"
        cancelText="Hủy"
        variant="danger"
        isLoading={deleteCVMutation.isPending}
      />

      {/* Confirm Delete Section Dialog */}
      <ConfirmDialog
        isOpen={deleteSectionConfirm.isOpen}
        onClose={() => setDeleteSectionConfirm({ cvId: "", sectionType: null, isOpen: false })}
        onConfirm={handleConfirmDeleteSection}
        title="Xóa phần CV"
        description="Bạn có chắc chắn muốn xóa phần này khỏi CV?"
        confirmText="Xóa"
        cancelText="Hủy"
        variant="danger"
        isLoading={deleteSectionMutation.isPending}
      />

      {/* Section Type Selection Modal */}
      <Modal
        isOpen={!!addingSectionForCV}
        onClose={closeSectionTypeSelection}
        title="Chọn loại phần để thêm"
        description="Chọn loại phần bạn muốn thêm vào CV"
        size="sm"
      >
        <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
          {SECTION_TYPES.map(({ type, label, icon, description }) => (
            <button
              key={type}
              onClick={() => handleSelectSectionType(type)}
              disabled={editingSection !== null && editingSection.id !== undefined}
              className="p-4 rounded-lg border border-border hover:border-primary/50 hover:bg-primary/5 transition-colors text-left flex flex-col items-center gap-2 disabled:opacity-50 disabled:cursor-not-allowed"
            >
              <div className="p-3 rounded-lg bg-primary/10 text-primary">{icon}</div>
              <span className="font-medium text-foreground text-sm">{label}</span>
              <span className="text-xs text-muted text-center">{description}</span>
            </button>
          ))}
        </div>
      </Modal>
    </div>
  );
}