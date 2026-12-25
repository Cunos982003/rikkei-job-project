import { useState, useEffect, useMemo, useRef } from "react";
import { Link } from "react-router-dom";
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
  EyeOff,
  Download,
  ExternalLink,
  Loader2,
  X,
  ChevronLeft,
  ChevronDown,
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
  Save,
  User,
  Award,
  Medal,
  Briefcase,
  FolderGit2,
  GraduationCap,
} from "lucide-react";
import { QRCodeSVG } from "qrcode.react";
import { AIDraftCompareModal } from "../../components/cv/AIDraftCompareModal";
import { TopCVTemplate } from "../../components/cv/TopCVTemplate";
import { CVAvatarEditor } from "../../components/cv/CVAvatarEditor";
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
  type CVPreviewResponse,
  type SectionPreviewData,
  type ProfileHeader,
  type ReorderCVSectionsRequest,
  getMyCVs,
  createCV,
  updateCV,
  deleteCV,
  upsertCVSection,
  deleteCVSection,
  getCVPreview,
  generateCVPDF,
  downloadPrivatePdf,
  reorderCVSections,
  profileApi,
} from "../../api/endpoints/profile.api";
import type { ApiResponse } from "../../api/types/api";
import { candidateKeys } from "../../api/queryKeys";

const SECTION_TYPES: {
  type: SectionType;
  label: string;
  topCvLabel: string;
  column: "left" | "right";
  icon: React.ReactNode;
  description: string;
}[] = [
  {
    type: "SUMMARY",
    label: "Mục tiêu nghề nghiệp",
    topCvLabel: "Mục tiêu nghề nghiệp",
    column: "right",
    icon: <FileText className="h-4 w-4" />,
    description: "Giới thiệu bản thân, định hướng nghề nghiệp",
  },
  {
    type: "EDUCATION",
    label: "Học vấn",
    topCvLabel: "Học vấn",
    column: "left",
    icon: <GraduationCap className="h-4 w-4" />,
    description: "Trình độ đào tạo, trường học, GPA",
  },
  {
    type: "SKILLS",
    label: "Kỹ năng",
    topCvLabel: "Kỹ năng",
    column: "left",
    icon: <Target className="h-4 w-4" />,
    description: "Kỹ năng đã xác thực và tự khai",
  },
  {
    type: "INTERNSHIP",
    label: "Kinh nghiệm / Thực tập",
    topCvLabel: "Kinh nghiệm làm việc / Thực tập",
    column: "right",
    icon: <Briefcase className="h-4 w-4" />,
    description: "Quá trình thực tập, đề tài, nhiệm vụ",
  },
  {
    type: "CERTIFICATES",
    label: "Chứng chỉ",
    topCvLabel: "Chứng chỉ",
    column: "right",
    icon: <Award className="h-4 w-4" />,
    description: "Chứng chỉ chuyên môn, ngoại ngữ",
  },
  {
    type: "PROJECTS",
    label: "Dự án",
    topCvLabel: "Dự án",
    column: "right",
    icon: <FolderGit2 className="h-4 w-4" />,
    description: "Dự án tiêu biểu, vai trò, công nghệ",
  },
  {
    type: "BADGES",
    label: "Huy hiệu",
    topCvLabel: "Huy hiệu",
    column: "right",
    icon: <Medal className="h-4 w-4" />,
    description: "Huy hiệu đạt được và nội dung chứng nhận",
  },
];

const LEFT_COLUMN_TYPES = new Set<SectionType>(["EDUCATION", "SKILLS"]);

function getSectionMeta(type: SectionType) {
  return SECTION_TYPES.find((s) => s.type === type);
}

function getSectionLabel(type: SectionType): string {
  return getSectionMeta(type)?.label || type;
}

function sortSections<T extends { sortOrder: number }>(sections: T[]): T[] {
  return [...sections].sort((a, b) => a.sortOrder - b.sortOrder);
}

function sanitizePdfFilename(title?: string): string {
  const clean = (title || "CV").replace(/[\\/:*?"<>|]/g, "_").trim();
  return `${clean || "CV"}.pdf`;
}

function formatDateVi(dateStr?: string | null): string | undefined {
  if (!dateStr) return undefined;
  const iso = /^(\d{4})-(\d{2})-(\d{2})/.exec(dateStr);
  if (iso) return `${iso[3]}/${iso[2]}/${iso[1]}`;
  return dateStr;
}

// Sortable TopCV Layout Block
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
  onToggleIncluded: (cvId: string, section: CVSectionDto, included: boolean) => void;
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
  onToggleIncluded,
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
    opacity: isDragging ? 0.55 : 1,
  };

  const label = getSectionLabel(section.sectionType);
  const isIncluded = section.included ?? true;
  const itemCount = section.itemIds?.length || 0;
  const availableItems = getAvailableItems(section.sectionType).length;

  return (
    <div ref={setNodeRef} style={style}>
      <div
        className={`flex items-center gap-2.5 p-2.5 rounded-lg border transition-all ${
          isDragging
            ? "bg-primary/5 border-primary shadow-md"
            : isIncluded
              ? "bg-surface border-border hover:border-primary/40"
              : "bg-background/60 border-dashed border-border opacity-75"
        }`}
      >
        <button
          type="button"
          className="p-1.5 rounded bg-slate-100 text-muted hover:text-foreground cursor-grab active:cursor-grabbing shrink-0"
          {...attributes}
          {...listeners}
          aria-label={`Kéo để sắp xếp ${label}`}
          title="Kéo thả để thay đổi thứ tự"
        >
          <GripVertical className="h-4 w-4" />
        </button>

        <button
          type="button"
          onClick={() => openSectionModal(section, editingCV)}
          className="flex-1 min-w-0 text-left"
        >
          <div className="flex items-center gap-1.5">
            <span className="font-medium text-xs sm:text-sm text-foreground truncate">{label}</span>
            {!isIncluded && (
              <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-200 text-muted shrink-0">
                Đã ẩn
              </span>
            )}
          </div>
          <p className="text-[11px] text-muted truncate">
            {section.sectionType === "SUMMARY"
              ? profileData?.data?.summary?.trim()
                ? "Lấy từ mục giới thiệu hồ sơ"
                : "Chưa có tóm tắt trong hồ sơ"
              : `${itemCount} / ${availableItems} mục`}
          </p>
        </button>

        <div className="flex items-center gap-1 shrink-0">
          {section.sectionType === "SUMMARY" && (
            <button
              type="button"
              onClick={() =>
                setAiDraftTarget({
                  cvId: editingCV.id,
                  section: "SUMMARY",
                  sectionTitle: "Mục tiêu nghề nghiệp",
                  currentText: profileData?.data?.summary || "",
                })
              }
              className="p-1.5 rounded text-primary hover:bg-primary/10"
              title="AI viết giúp"
            >
              <Sparkles className="h-3.5 w-3.5" />
            </button>
          )}
          {section.sectionType === "PROJECTS" && (
            <button
              type="button"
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
              className="p-1.5 rounded text-primary hover:bg-primary/10"
              title="AI viết giúp"
            >
              <Sparkles className="h-3.5 w-3.5" />
            </button>
          )}
          <button
            type="button"
            onClick={() => onToggleIncluded(editingCV.id, section, !isIncluded)}
            className="p-1.5 rounded text-muted hover:text-foreground hover:bg-slate-100"
            title={isIncluded ? "Ẩn mục này khỏi CV" : "Hiển thị mục này"}
          >
            {isIncluded ? <Eye className="h-3.5 w-3.5 text-emerald-600" /> : <EyeOff className="h-3.5 w-3.5" />}
          </button>
          <button
            type="button"
            onClick={() => openSectionModal(section, editingCV)}
            className="p-1.5 rounded text-muted hover:text-primary hover:bg-primary/10"
            title="Chọn nội dung"
          >
            <Edit2 className="h-3.5 w-3.5" />
          </button>
          <button
            type="button"
            onClick={() => handleDeleteSection(editingCV.id, section.sectionType)}
            className="p-1.5 rounded text-rose-500 hover:bg-rose-50"
            title="Chuyển về mục chưa sử dụng"
          >
            <Trash2 className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>
    </div>
  );
}

// Responsive A4 TopCV Preview wrapper using real 794px A4 width
interface A4PreviewProps {
  title: string;
  targetPosition?: string;
  header?: ProfileHeader;
  sections: SectionPreviewData[];
  publicToken?: string;
  isPublic?: boolean;
  publicBaseUrl: string;
  onSectionClick?: (sectionType: SectionType) => void;
}

const A4_WIDTH_PX = 794;

function A4Preview({
  title,
  targetPosition,
  header,
  sections,
  publicToken,
  isPublic,
  publicBaseUrl,
  onSectionClick,
}: A4PreviewProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const paperRef = useRef<HTMLDivElement>(null);
  const [fitScale, setFitScale] = useState(0.75);
  const [zoomMultiplier, setZoomMultiplier] = useState(1);
  const [paperHeight, setPaperHeight] = useState(1123);

  useEffect(() => {
    const container = containerRef.current;
    const paper = paperRef.current;
    if (!container) return;

    const updateSizes = () => {
      const availableW = Math.max(container.clientWidth - 24, 300);
      const nextFit = Math.min(availableW / A4_WIDTH_PX, 1);
      setFitScale(nextFit);
      if (paper) {
        setPaperHeight(Math.max(paper.scrollHeight, 1123));
      }
    };

    updateSizes();
    const ro = new ResizeObserver(updateSizes);
    ro.observe(container);
    if (paper) ro.observe(paper);

    return () => ro.disconnect();
  }, [sections, header, title, targetPosition]);

  const effectiveScale = Math.max(0.35, Math.min(fitScale * zoomMultiplier, 1.4));

  return (
    <Card className="sticky top-4 flex flex-col max-h-[calc(100vh-5rem)]">
      <CardHeader className="flex-shrink-0 py-3 px-4 border-b border-border">
        <div className="flex items-center justify-between gap-2 flex-wrap">
          <div>
            <CardTitle className="flex items-center gap-2 text-base">
              <LayoutDashboard className="h-4 w-4 text-primary" />
              <span>Xem trước CV chuẩn TopCV</span>
            </CardTitle>
            <CardDescription className="text-xs">
              Khổ A4 • Đồng bộ trực tiếp với file PDF xuất ra
            </CardDescription>
          </div>
          <div className="flex items-center gap-1.5">
            <Badge variant="outline" size="sm">
              {Math.round(effectiveScale * 100)}%
            </Badge>
            <div className="flex items-center gap-0.5 p-0.5 bg-slate-100 rounded-lg">
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => setZoomMultiplier((z) => Math.max(0.6, +(z - 0.1).toFixed(2)))}
                className="h-7 w-7 p-0"
                aria-label="Thu nhỏ"
              >
                <Minus className="h-3.5 w-3.5" />
              </Button>
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => setZoomMultiplier(1)}
                className="h-7 w-7 p-0"
                aria-label="Vừa khung"
                title="Vừa khung"
              >
                <RotateCcw className="h-3.5 w-3.5" />
              </Button>
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => setZoomMultiplier((z) => Math.min(1.5, +(z + 0.1).toFixed(2)))}
                className="h-7 w-7 p-0"
                aria-label="Phóng to"
              >
                <Plus className="h-3.5 w-3.5" />
              </Button>
            </div>
          </div>
        </div>
      </CardHeader>

      <CardContent className="flex-1 overflow-auto p-3 bg-slate-200/70">
        <div ref={containerRef} className="w-full flex justify-center">
          <div
            style={{
              width: `${A4_WIDTH_PX * effectiveScale}px`,
              height: `${paperHeight * effectiveScale}px`,
              position: "relative",
            }}
          >
            <div
              ref={paperRef}
              style={{
                width: `${A4_WIDTH_PX}px`,
                transform: `scale(${effectiveScale})`,
                transformOrigin: "top left",
              }}
            >
              <TopCVTemplate
                title={title}
                targetPosition={targetPosition}
                header={header}
                sections={sections}
                publicToken={publicToken}
                isPublic={isPublic}
                publicBaseUrl={publicBaseUrl}
                onSectionClick={onSectionClick}
              />
            </div>
          </div>
        </div>
      </CardContent>
    </Card>
  );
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
  const [cvForm, setCvForm] = useState<CreateCVRequest & { isPublic?: boolean }>({
    title: "",
    targetPosition: "",
    template: "RIKKEI_STANDARD",
    isPublic: false,
  });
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
  const sectionFormDebounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const cvFormDebounceRef = useRef<ReturnType<typeof setTimeout> | null>(null);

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

  const activePreviewCvId = activeTab === "preview" ? selectedCVForPreview?.id : editingCV?.id;

  const {
    data: previewQueryData,
    isLoading: previewLoading,
    refetch: refetchPreview,
  } = useQuery({
    queryKey: activePreviewCvId ? candidateKeys.profile.cvs.preview(activePreviewCvId) : ["cv-preview-none"],
    queryFn: () => getCVPreview(activePreviewCvId!),
    enabled: Boolean(activePreviewCvId && (activeTab === "editor" || activeTab === "preview")),
    staleTime: 10 * 1000,
  });

  // Profile data queries
  const { data: profileData } = useQuery({
    queryKey: candidateKeys.profile.detail(user?.id),
    queryFn: () => profileApi.getMyProfile(),
    enabled: Boolean(user?.id && (activeTab === "editor" || activeTab === "preview")),
    staleTime: 0,
  });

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
    return "CV TopCV mới";
  };

  useEffect(() => {
    if (activeTab === "editor" && !editingCV && !cvForm.title) {
      const defaultTitle = buildDefaultCVTitle();
      if (defaultTitle) {
        setCvForm((prev) => ({
          ...prev,
          title: prev.title || defaultTitle,
          targetPosition: prev.targetPosition || profileData?.data?.headline || "",
        }));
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

  const { data: badgesData } = useQuery({
    queryKey: candidateKeys.profile.badges(user?.id),
    queryFn: async () => {
      try {
        return await profileApi.getMyBadges();
      } catch {
        return { success: true, statusCode: 200, message: "", data: [], timestamp: "" };
      }
    },
    enabled: Boolean(user?.id && activeTab === "editor"),
    staleTime: 5 * 60 * 1000,
    retry: false,
  });

  const grantedBadges = useMemo(
    () => (badgesData?.data ?? []).filter((b) => b.granted),
    [badgesData?.data]
  );

  // Fallback live header & sections when creating a new CV (before saving) or while preview loads
  const fallbackHeader = useMemo<ProfileHeader>(() => {
    const p = profileData?.data;
    const projects = portfolioData?.data ?? [];
    const githubUrl = projects.find((pr) => pr.repoUrl)?.repoUrl;
    const portfolioUrl = projects.find((pr) => pr.demoUrl)?.demoUrl;
    return {
      fullName: p?.fullName || user?.fullName,
      avatarUrl: p?.avatarUrl,
      email: p?.email || user?.email,
      phone: p?.phone,
      address: p?.address,
      dob: formatDateVi(p?.dob),
      gender: p?.gender,
      headline: p?.headline,
      program: p?.program,
      classCode: p?.classCode,
      courseName: p?.courseName,
      githubUrl,
      portfolioUrl,
    };
  }, [profileData?.data, portfolioData?.data, user?.fullName, user?.email]);

  const draftLiveSections = useMemo<SectionPreviewData[]>(() => {
    const sections: SectionPreviewData[] = [];
    if (profileData?.data?.summary) {
      sections.push({
        sectionType: "SUMMARY",
        included: true,
        sortOrder: 0,
        data: { summary: profileData.data.summary },
      });
    }
    if ((educationsData?.data?.length ?? 0) > 0) {
      sections.push({
        sectionType: "EDUCATION",
        included: true,
        sortOrder: 1,
        data: (educationsData?.data ?? []).map((e) => ({
          id: e.id || "",
          school: e.school,
          major: e.major,
          fromDate: formatDateVi(e.fromDate),
          toDate: formatDateVi(e.toDate),
          gpa: e.gpa != null ? String(e.gpa) : undefined,
          note: e.note,
        })),
      });
    }
    if ((skillsData?.data?.length ?? 0) > 0) {
      sections.push({
        sectionType: "SKILLS",
        included: true,
        sortOrder: 2,
        data: (skillsData?.data ?? []).map((s) => ({
          skillId: s.skillId,
          skillName: s.skillName,
          level: s.level,
          verifiedScore: s.verifiedScore ?? undefined,
          selfScore: s.selfScore ?? undefined,
          verificationStatus: s.verifiedScore != null ? "Đã xác thực" : "Tự khai",
        })),
      });
    }
    if ((internshipsData?.data?.length ?? 0) > 0) {
      sections.push({
        sectionType: "INTERNSHIP",
        included: true,
        sortOrder: 3,
        data: internshipsData?.data ?? [],
      });
    }
    if ((certificatesData?.data?.length ?? 0) > 0) {
      sections.push({
        sectionType: "CERTIFICATES",
        included: true,
        sortOrder: 4,
        data: (certificatesData?.data ?? []).map((c) => ({
          id: c.id || "",
          name: c.name,
          issuer: c.issuer,
          issuedAt: formatDateVi(c.issuedAt),
          expiresAt: formatDateVi(c.expiresAt),
        })),
      });
    }
    if ((portfolioData?.data?.length ?? 0) > 0) {
      sections.push({
        sectionType: "PROJECTS",
        included: true,
        sortOrder: 5,
        data: (portfolioData?.data ?? []).filter((p) => p.visible !== false).map((p) => ({
          id: p.id,
          name: p.name,
          role: p.role,
          description: p.description,
          techStack: p.techStack,
          repoUrl: p.repoUrl,
          demoUrl: p.demoUrl,
          startDate: formatDateVi(p.startDate),
          endDate: formatDateVi(p.endDate),
        })),
      });
    }
    if (grantedBadges.length > 0) {
      sections.push({
        sectionType: "BADGES",
        included: true,
        sortOrder: 6,
        data: grantedBadges.map((b) => {
          const ruleDesc = b.ruleDescription?.trim() || "";
          const reason = b.grantReason?.trim() || "";
          const description =
            ruleDesc && reason && reason.toLowerCase() !== ruleDesc.toLowerCase()
              ? `${ruleDesc} (${reason})`
              : ruleDesc || reason || undefined;
          return {
            id: b.id,
            code: b.code,
            name: b.name,
            icon: b.icon,
            description,
            grantedAt: formatDateVi(b.grantedAt),
          };
        }),
      });
    }
    return sections;
  }, [
    profileData?.data?.summary,
    educationsData?.data,
    skillsData?.data,
    internshipsData?.data,
    certificatesData?.data,
    portfolioData?.data,
    grantedBadges,
  ]);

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
      for (const tk of text.toLowerCase().split(/[\s,;/|()-]+/)) {
        if (tk.length >= 3) profileTokens.add(tk);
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
    onSuccess: (response, _variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (response.data) {
        const created = response.data;
        const isPublicVal = (created as CV & { public?: boolean }).isPublic ?? (created as CV & { public?: boolean }).public ?? false;
        const normalized = { ...created, isPublic: isPublicVal };
        setEditingCV(normalized);
        setCvForm({
          title: normalized.title,
          targetPosition: normalized.targetPosition || "",
          template: normalized.template || "RIKKEI_STANDARD",
          isPublic: isPublicVal,
        });
        toast.success("Tạo CV thành công!");
      }
    },
    onError: (error: { response?: { data?: { message?: string; statusCode?: number }; status?: number } }) => {
      const statusCode = error?.response?.status ?? error?.response?.data?.statusCode;
      const message = error?.response?.data?.message || "Tạo CV thất bại";
      if (statusCode === 409) {
        toast.error(message);
      } else {
        setErrors({ form: message });
        toast.error(message);
      }
    },
  });

  const updateCVMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: UpdateCVRequest }) => updateCV(cvId, data),
    onSuccess: (response) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (response.data) {
        const updated = response.data as CV & { public?: boolean };
        const isPublicVal = updated.isPublic ?? updated.public ?? false;
        setEditingCV((prev) => (prev ? { ...prev, ...updated, isPublic: isPublicVal } : null));
        setSelectedCVForPreview((prev) =>
          prev && prev.id === updated.id ? { ...prev, ...updated, isPublic: isPublicVal } : prev
        );
        queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.preview(updated.id) });
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      const msg = error?.response?.data?.message || "Cập nhật CV thất bại";
      setErrors({ form: msg });
      toast.error(msg);
    },
  });

  const deleteCVMutation = useMutation({
    mutationFn: (cvId: string) => deleteCV(cvId),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      toast.success("Đã xóa CV");
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Xóa CV thất bại");
    },
  });

  const upsertSectionMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: UpdateCVSectionRequest; keepOpen?: boolean }) =>
      upsertCVSection(cvId, data),
    onSuccess: (response, variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (editingCV && response.data) {
        const newSection = response.data;
        setEditingCV((prev) => {
          if (!prev) return null;
          const sections = prev.sections || [];
          const idx = sections.findIndex((s) => s.sectionType === newSection.sectionType);
          if (idx >= 0) {
            const copy = [...sections];
            copy[idx] = newSection;
            return { ...prev, sections: copy };
          }
          return { ...prev, sections: [...sections, newSection] };
        });
        queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.preview(variables.cvId) });
      }
      if (editingSection && !variables.keepOpen) {
        closeSectionModal();
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      const msg = error?.response?.data?.message || "Cập nhật mục CV thất bại";
      setSectionErrors({ form: msg });
      toast.error(msg);
    },
  });

  const deleteSectionMutation = useMutation({
    mutationFn: ({ cvId, sectionType }: { cvId: string; sectionType: SectionType }) =>
      deleteCVSection(cvId, sectionType),
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (editingCV) {
        setEditingCV((prev) =>
          prev ? { ...prev, sections: (prev.sections || []).filter((s) => s.sectionType !== variables.sectionType) } : null
        );
        queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.preview(variables.cvId) });
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Xóa mục CV thất bại");
    },
  });

  const downloadPrivatePdfMutation = useMutation({
    mutationFn: ({ cvId }: { cvId: string; filename: string }) =>
      downloadPrivatePdf(cvId, { baseUrl: window.location.origin }),
    onSuccess: (response, variables) => {
      // The response is ApiResponse<Blob> where data is the actual blob
      // due to axios interceptor wrapping the blob response
      const blob = response.data;
      if (blob && blob instanceof Blob) {
        // Validate that the blob is a PDF by checking magic bytes
        if (blob.size > 0) {
          // Check first few bytes for PDF signature (%PDF)
          const reader = new FileReader();
          reader.onload = () => {
            const uint8Array = new Uint8Array(reader.result as ArrayBuffer);
            const isPdf = uint8Array.length >= 4 &&
              uint8Array[0] === 0x25 && // %
              uint8Array[1] === 0x50 && // P
              uint8Array[2] === 0x44 && // D
              uint8Array[3] === 0x46;   // F

            if (!isPdf) {
              console.error("Downloaded file is not a valid PDF. First bytes:",
                Array.from(uint8Array.slice(0, 8)).map(b => b.toString(16).padStart(2, '0')).join(' '));
              toast.error("File tải về không phải PDF hợp lệ. Vui lòng thử lại.");
              return;
            }

            const url = window.URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = variables.filename;
            document.body.appendChild(a);
            a.click();
            window.URL.revokeObjectURL(url);
            document.body.removeChild(a);
            toast.success("Đã tải file PDF!");
          };
          reader.readAsArrayBuffer(blob.slice(0, 8));
        } else {
          toast.error("File PDF rỗng. Vui lòng thử lại.");
        }
      } else {
        console.error("Unexpected response format:", response);
        toast.error("Phản hồi từ máy chủ không đúng định dạng. Vui lòng thử lại.");
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message || "Tải PDF thất bại");
    },
  });

  const generatePDFMutation = useMutation({
    mutationFn: ({ cvId }: { cvId: string; filename: string }) =>
      generateCVPDF(cvId, window.location.origin),
    onSuccess: (res: ApiResponse<GeneratePDFResponse>, variables) => {
      setGeneratingPDF(null);
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      if (res.data?.pdfUrl) {
        downloadPrivatePdfMutation.mutate({ cvId: variables.cvId, filename: variables.filename });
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
      toast.success("Đã sao chép link CV công khai");
      setTimeout(() => setCopiedPublicUrl(null), 2000);
    },
  });

  const reorderCVSectionsMutation = useMutation({
    mutationFn: ({ cvId, data }: { cvId: string; data: ReorderCVSectionsRequest }) =>
      reorderCVSections(cvId, data),
    onMutate: async ({ cvId, data }) => {
      if (editingCV?.id === cvId) {
        const newSections = (editingCV.sections || []).map((s) => ({
          ...s,
          sortOrder: data.sectionIds.indexOf(s.id),
        }));
        setEditingCV((prev) => (prev ? { ...prev, sections: newSections } : null));
      }
    },
    onError: (error: { response?: { data?: { message?: string } } }) => {
      toast.error(error?.response?.data?.message ?? "Sắp xếp lại thất bại");
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      refetchPreview();
    },
    onSettled: (_d, _e, variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.preview(variables.cvId) });
    },
  });

  // Handlers
  const closeCVModal = () => {
    setEditingCV(null);
    setEditingSection(null);
    setCvForm({ title: "", targetPosition: "", template: "RIKKEI_STANDARD", isPublic: false });
    setErrors({});
    setActiveTab("list");
  };

  const handleAvatarChange = (newAvatarUrl: string, mode: "profile" | "custom" | "remove") => {
    const cvId = editingCV?.id || selectedCVForPreview?.id;
    if (editingCV) {
      setEditingCV((prev) =>
        prev
          ? {
              ...prev,
              headerOverride: mode === "profile" ? null : { ...(prev.headerOverride || {}), avatarUrl: newAvatarUrl },
            }
          : prev
      );
    }
    if (cvId) {
      queryClient.setQueryData(
        candidateKeys.profile.cvs.preview(cvId),
        (old: ApiResponse<CVPreviewResponse> | undefined) => {
          if (!old?.data) return old;
          return {
            ...old,
            data: {
              ...old.data,
              header: {
                ...(old.data.header || {}),
                avatarUrl: newAvatarUrl,
              },
            },
          };
        }
      );
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.preview(cvId) });
    }
    queryClient.invalidateQueries({ queryKey: candidateKeys.profile.detail(user?.id) });
    queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.list(user?.id) });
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
    setEditingSection(null);
    if (cv) {
      const isPublicVal = cv.isPublic ?? (cv as CV & { public?: boolean }).public ?? false;
      setEditingCV({ ...cv, isPublic: isPublicVal });
      setCvForm({
        title: cv.title,
        targetPosition: cv.targetPosition || "",
        template: cv.template || "RIKKEI_STANDARD",
        isPublic: isPublicVal,
      });
    } else {
      setEditingCV(null);
      setCvForm({
        title: buildDefaultCVTitle(),
        targetPosition: profileData?.data?.headline || "",
        template: "RIKKEI_STANDARD",
        isPublic: false,
      });
    }
    setActiveTab("editor");
  };

  const validateCvForm = (form: CreateCVRequest & { isPublic?: boolean }) => {
    const nextErrors: Record<string, string> = {};
    if (!form.title.trim()) nextErrors.title = "Tiêu đề CV không được để trống";
    if (form.title.length > 200) nextErrors.title = "Tiêu đề tối đa 200 ký tự";
    if ((form.targetPosition || "").length > 200) nextErrors.targetPosition = "Vị trí mục tiêu tối đa 200 ký tự";
    setErrors(nextErrors);
    return Object.keys(nextErrors).length === 0;
  };

  const handleSaveCV = async (): Promise<CV | null> => {
    if (!validateCvForm(cvForm)) return null;
    if (editingCV?.id) {
      const res = await updateCVMutation.mutateAsync({
        cvId: editingCV.id,
        data: {
          title: cvForm.title.trim(),
          targetPosition: cvForm.targetPosition?.trim() || "",
          template: cvForm.template || "RIKKEI_STANDARD",
          isPublic: Boolean(cvForm.isPublic),
        },
      });
      toast.success("Đã lưu thay đổi CV");
      return res.data ?? editingCV;
    } else {
      const res = await createCVMutation.mutateAsync({
        title: cvForm.title.trim(),
        targetPosition: cvForm.targetPosition?.trim() || undefined,
        template: cvForm.template || "RIKKEI_STANDARD",
        isPublic: Boolean(cvForm.isPublic),
      });
      return res.data ?? null;
    }
  };

  const handleSaveAndPreview = async () => {
    try {
      const saved = await handleSaveCV();
      if (saved) {
        setSelectedCVForPreview(saved);
        setActiveTab("preview");
      }
    } catch {
      // Errors handled by mutation onError
    }
  };

  const autoSaveCVForm = (nextForm: CreateCVRequest & { isPublic?: boolean }) => {
    if (!editingCV?.id) return;
    if (cvFormDebounceRef.current) clearTimeout(cvFormDebounceRef.current);

    cvFormDebounceRef.current = setTimeout(() => {
      if (!validateCvForm(nextForm)) return;
      updateCVMutation.mutate({
        cvId: editingCV.id,
        data: {
          title: nextForm.title.trim(),
          targetPosition: nextForm.targetPosition?.trim() || "",
          template: nextForm.template || "RIKKEI_STANDARD",
          isPublic: Boolean(nextForm.isPublic),
        },
      });
    }, 700);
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

  const openSectionModal = (section?: CVSectionDto, cv?: CV, sectionType?: SectionType) => {
    setSectionErrors({});
    if (cv) {
      setEditingCV(cv);
      setActiveTab("editor");
    }
    if (section) {
      setEditingSection(section);
      setSectionForm({
        sectionType: section.sectionType,
        itemIds: section.itemIds || [],
        included: section.included,
        sortOrder: section.sortOrder,
      });
    } else if (sectionType) {
      const targetCv = cv || editingCV;
      if (!targetCv) return;
      const existing = targetCv.sections || [];
      const nextOrder = existing.length > 0 ? Math.max(...existing.map((s) => s.sortOrder)) + 1 : 0;
      const allIds = getAvailableItems(sectionType).map((item: any) => String(item.id || item.skillId));
      upsertSectionMutation.mutate({
        cvId: targetCv.id,
        data: {
          sectionType,
          itemIds: sectionType === "SUMMARY" ? [] : allIds,
          included: true,
          sortOrder: nextOrder,
        },
        keepOpen: true,
      });
    } else {
      if (cv) {
        setAddingSectionForCV(cv);
      } else if (editingCV) {
        setAddingSectionForCV(editingCV);
      }
    }
  };

  const handleSelectSectionType = (sectionType: SectionType) => {
    setAddingSectionForCV(null);
    const cv = editingCV;
    if (!cv) return;
    const existing = cv.sections || [];
    const found = existing.find((s) => s.sectionType === sectionType);
    if (found) {
      openSectionModal(found, cv);
      return;
    }
    const nextOrder = existing.length > 0 ? Math.max(...existing.map((s) => s.sortOrder)) + 1 : 0;
    const defaultIds =
      sectionType === "SUMMARY"
        ? []
        : getAvailableItems(sectionType).map((item: any) => String(item.id || item.skillId));
    setEditingSection({ sectionType } as CVSectionDto);
    setSectionForm({
      sectionType,
      itemIds: defaultIds,
      included: true,
      sortOrder: nextOrder,
    });
    upsertSectionMutation.mutate({
      cvId: cv.id,
      data: {
        sectionType,
        itemIds: defaultIds,
        included: true,
        sortOrder: nextOrder,
      },
      keepOpen: true,
    });
  };

  const handleDeleteSection = (cvId: string, sectionType: SectionType) => {
    setDeleteSectionConfirm({ cvId, sectionType, isOpen: true });
  };

  const handleToggleSectionIncluded = (cvId: string, section: CVSectionDto, included: boolean) => {
    upsertSectionMutation.mutate({
      cvId,
      data: {
        sectionType: section.sectionType,
        itemIds: section.sectionType === "SUMMARY" ? [] : section.itemIds,
        included,
        sortOrder: section.sortOrder,
      },
      keepOpen: true,
    });
  };

  const handleConfirmDeleteSection = () => {
    if (deleteSectionConfirm.sectionType) {
      deleteSectionMutation.mutate({
        cvId: deleteSectionConfirm.cvId,
        sectionType: deleteSectionConfirm.sectionType,
      });
    }
    setDeleteSectionConfirm({ cvId: "", sectionType: null, isOpen: false });
  };

  const handleGenerateAndDownloadPDF = (cv: CV) => {
    setGeneratingPDF({ cvId: cv.id });
    generatePDFMutation.mutate({ cvId: cv.id, filename: sanitizePdfFilename(cv.title) });
  };

  const handlePreviewCV = (cv: CV) => {
    const isPublicVal = cv.isPublic ?? (cv as CV & { public?: boolean }).public ?? false;
    setSelectedCVForPreview({ ...cv, isPublic: isPublicVal });
    setActiveTab("preview");
  };

  const closePreview = () => {
    setSelectedCVForPreview(null);
    setActiveTab("list");
  };

  const handleCopyPublicUrl = (publicUrl: string) => {
    copyPublicUrlMutation.mutate(publicUrl);
  };

  const getAvailableItems = (sectionType: SectionType) => {
    switch (sectionType) {
      case "SUMMARY":
        return [];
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
      case "BADGES":
        return grantedBadges;
      default:
        return [];
    }
  };

  const isItemSelected = (sectionType: SectionType, itemId: string) => {
    if (editingSection?.sectionType === sectionType) {
      return sectionForm.itemIds?.includes(itemId) ?? false;
    }
    const section = editingCV?.sections?.find((s) => s.sectionType === sectionType);
    return section?.itemIds?.includes(itemId) ?? false;
  };

  const updateSectionItems = (sectionType: SectionType, newItemIds: string[]) => {
    if (!editingCV) return;
    const nextForm: UpdateCVSectionRequest = {
      sectionType,
      itemIds: newItemIds,
      included: sectionForm.included ?? true,
      sortOrder: sectionForm.sortOrder ?? 0,
    };
    setSectionForm(nextForm);
    setEditingCV((prev) => {
      if (!prev) return null;
      const sections = prev.sections || [];
      return {
        ...prev,
        sections: sections.map((s) =>
          s.sectionType === sectionType ? { ...s, itemIds: newItemIds } : s
        ),
      };
    });

    if (sectionFormDebounceRef.current) clearTimeout(sectionFormDebounceRef.current);
    sectionFormDebounceRef.current = setTimeout(() => {
      upsertSectionMutation.mutate({
        cvId: editingCV.id,
        data: nextForm,
        keepOpen: true,
      });
    }, 350);
  };

  const toggleItemSelection = (sectionType: SectionType, itemId: string) => {
    const currentItemIds = sectionForm.itemIds ?? editingCV?.sections?.find((s) => s.sectionType === sectionType)?.itemIds ?? [];
    const newItemIds = currentItemIds.includes(itemId)
      ? currentItemIds.filter((id) => id !== itemId)
      : [...currentItemIds, itemId];
    updateSectionItems(sectionType, newItemIds);
  };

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
        return item.topicName || item.batchName || "Thực tập";
      case "BADGES":
        return item.name;
      default:
        return item.name || item.title || "Không tên";
    }
  };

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
        return `${item.batchName || ""} ${item.groupName ? `| ${item.groupName}` : ""}`;
      case "BADGES": {
        const desc = item.ruleDescription?.trim() || item.grantReason?.trim() || "";
        const date = formatDateVi(item.grantedAt);
        return [date ? `Đạt: ${date}` : "", desc].filter(Boolean).join(" • ");
      }
      default:
        return "";
    }
  };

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
        <Button variant="outline" size="sm" onClick={() => refetchCVs()} leftIcon={<Loader2 className="h-4 w-4" />} className="gap-2 mt-4">
          Thử lại
        </Button>
      </div>
    );
  }

  const publicBaseUrl = window.location.origin;

  const existingSections = sortSections(editingCV?.sections || []);
  const leftColumnSections = existingSections.filter((s) => LEFT_COLUMN_TYPES.has(s.sectionType));
  const rightColumnSections = existingSections.filter((s) => !LEFT_COLUMN_TYPES.has(s.sectionType));
  const usedTypes = new Set(existingSections.map((s) => s.sectionType));
  const unusedSectionTypes = SECTION_TYPES.filter((s) => !usedTypes.has(s.type));

  const handleColumnDragEnd = (column: "left" | "right", event: DragEndEvent) => {
    const { active, over } = event;
    if (!over || active.id === over.id || !editingCV) return;

    const columnList = column === "left" ? leftColumnSections : rightColumnSections;
    const otherList = column === "left" ? rightColumnSections : leftColumnSections;

    const ids = columnList.map((s) => s.id);
    const oldIdx = ids.indexOf(active.id as string);
    const newIdx = ids.indexOf(over.id as string);
    if (oldIdx < 0 || newIdx < 0) return;

    const reorderedColumn = arrayMove(columnList, oldIdx, newIdx);
    const combinedIds =
      column === "left"
        ? [...reorderedColumn.map((s) => s.id), ...otherList.map((s) => s.id)]
        : [...otherList.map((s) => s.id), ...reorderedColumn.map((s) => s.id)];

    reorderCVSectionsMutation.mutate({
      cvId: editingCV.id,
      data: { sectionIds: combinedIds },
    });
  };

  return (
    <div className="space-y-6">
      {/* Header (hidden when in full TopCV editor to give maximum workspace, shown on list) */}
      {activeTab === "list" && (
        <>
          <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
            <div className="flex items-center gap-3">
              <div className="p-3 rounded-xl bg-primary/10">
                <FileText className="h-6 w-6 text-primary" />
              </div>
              <div>
                <h2 className="text-xl font-bold text-foreground">CV của tôi</h2>
                <p className="text-sm text-muted mt-0.5">
                  Tạo CV chuẩn TopCV từ hồ sơ, xem trước trực tiếp, chia sẻ QR và tải file PDF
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
            <div className="flex flex-wrap items-center gap-4 text-sm text-muted bg-background/60 rounded-lg p-4">
              <span className="flex items-center gap-1">
                <FileText className="h-4 w-4" />
                <strong className="text-foreground">{cvs.length}</strong> / 5 CV
              </span>
              {cvs.length >= 5 && (
                <Badge variant="warning" size="sm">Đã đạt tối đa</Badge>
              )}
            </div>
          )}
        </>
      )}

      {/* List View */}
      {activeTab === "list" && (
        <div className="space-y-4">
          {cvs.length === 0 ? (
            <Card className="border-dashed border-primary/20 bg-primary/5">
              <CardContent className="py-16 text-center">
                <div className="mx-auto mb-4 p-4 rounded-full bg-primary/10 w-20 h-20 flex items-center justify-center">
                  <FileText className="h-10 w-10 text-primary" />
                </div>
                <h3 className="text-lg font-semibold text-foreground mb-2">Chưa có CV nào</h3>
                <p className="text-muted text-sm mb-6 max-w-sm mx-auto">
                  Hãy tạo CV đầu tiên chuẩn mẫu TopCV từ dữ liệu hồ sơ năng lực của bạn
                </p>
                <Button
                  variant="primary"
                  onClick={() => openCVModal()}
                  leftIcon={<Plus className="h-4 w-4" />}
                  size="lg"
                  className="gap-2"
                >
                  Tạo CV đầu tiên
                </Button>
              </CardContent>
            </Card>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
              {cvs.map((cv: CV, index: number) => {
                const isCvPublic = cv.isPublic ?? (cv as CV & { public?: boolean }).public ?? false;
                return (
                  <Card
                    key={cv.id}
                    hoverable
                    className="h-full flex flex-col relative overflow-hidden transition-all duration-300 group"
                    style={{ animationDelay: `${index * 50}ms` }}
                  >
                    <CardContent className="p-5 flex flex-1 flex-col gap-3">
                      <div className="flex items-start justify-between gap-2">
                        <h4
                          className="font-semibold text-foreground truncate min-w-0 group-hover:text-primary transition-colors"
                          title={cv.title}
                        >
                          {cv.title}
                        </h4>
                        <div className="flex items-center gap-1 shrink-0">
                          {isCvPublic ? (
                            <Badge variant="verified" size="sm" showIcon className="gap-1 whitespace-nowrap">
                              <Eye className="h-2.5 w-2.5" />
                              Công khai
                            </Badge>
                          ) : (
                            <Badge variant="outline" size="sm" showIcon className="gap-1 whitespace-nowrap">
                              <EyeOff className="h-2.5 w-2.5" />
                              Riêng tư
                            </Badge>
                          )}
                        </div>
                      </div>

                      {cv.targetPosition && (
                        <div className="flex items-center gap-2 text-xs text-muted">
                          <Target className="h-3.5 w-3.5 shrink-0" />
                          <span className="truncate">{cv.targetPosition}</span>
                        </div>
                      )}

                      <div className="flex items-center gap-4 text-xs text-muted">
                        <span className="flex items-center gap-1">
                          <FileText className="h-3.5 w-3.5" />
                          {cv.sections?.filter((s) => s.included).length || 0} mục đang bật
                        </span>
                        {cv.pdfUrl && (
                          <span className="flex items-center gap-1 text-emerald-600">
                            <Download className="h-3.5 w-3.5" />
                            Đã xuất PDF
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
                            <span>Sửa</span>
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            className="flex-1 flex items-center justify-center gap-1"
                            onClick={() => handlePreviewCV(cv)}
                            title="Xem CV"
                          >
                            <Eye className="h-4 w-4" />
                            <span>Xem</span>
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            className="flex-1 flex items-center justify-center gap-1"
                            onClick={() => handleGenerateAndDownloadPDF(cv)}
                            title="Tải file PDF"
                            isLoading={
                              generatingPDF?.cvId === cv.id ||
                              (downloadPrivatePdfMutation.isPending && downloadPrivatePdfMutation.variables?.cvId === cv.id)
                            }
                          >
                            <Download className="h-4 w-4" />
                            <span>Tải PDF</span>
                          </Button>
                        </div>
                        <div className="flex flex-wrap gap-2">
                          {isCvPublic && (
                            <Button
                              variant="outline"
                              size="sm"
                              className="flex-1 flex items-center justify-center gap-1"
                              onClick={() => handleCopyPublicUrl(`${publicBaseUrl}/p/${cv.publicToken}`)}
                              title="Sao chép link QR công khai"
                            >
                              <ExternalLink className="h-4 w-4" />
                              <span>Chia sẻ QR</span>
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
                            <span>Xóa</span>
                          </Button>
                        </div>
                      </div>

                      {/* Sections summary */}
                      <div className="pt-2 border-t border-border">
                        <div className="flex items-center justify-between mb-2">
                          <span className="text-xs font-medium text-muted flex items-center gap-1">
                            <FileText className="h-3.5 w-3.5" />
                            Bố cục ({cv.sections?.length || 0}/{SECTION_TYPES.length} mục)
                          </span>
                          <Button
                            variant="outline"
                            size="sm"
                            leftIcon={<Plus className="h-3 w-3" />}
                            onClick={() => openSectionModal(undefined, cv)}
                            disabled={cv.sections && cv.sections.length >= SECTION_TYPES.length}
                          >
                            Thêm mục
                          </Button>
                        </div>
                        {cv.sections && cv.sections.length > 0 ? (
                          <div className="flex flex-wrap gap-1.5">
                            {sortSections(cv.sections).map((section: CVSectionDto) => (
                              <Badge
                                key={section.id}
                                variant={section.included ? "default" : "outline"}
                                size="sm"
                                className="cursor-pointer"
                                onClick={() => openSectionModal(section, cv)}
                              >
                                {getSectionLabel(section.sectionType)}
                                {!section.included && " (ẩn)"}
                              </Badge>
                            ))}
                          </div>
                        ) : (
                          <p className="text-xs text-muted text-center py-2">
                            Chưa có mục nào. Nhấn "Thêm mục" để cấu hình.
                          </p>
                        )}
                      </div>
                    </CardContent>
                  </Card>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* TopCV Editor View */}
      {activeTab === "editor" && (
        <div className="space-y-4">
          {/* TopCV Editor Header Toolbar */}
          <Card className="!overflow-visible border-primary/20 shadow-sm">
            <CardContent className="p-4">
              <div className="flex flex-col xl:flex-row xl:items-end justify-between gap-4">
                <div className="flex items-start sm:items-center gap-3 flex-1 min-w-0">
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={closeCVModal}
                    leftIcon={<ChevronLeft className="h-4 w-4" />}
                    className="shrink-0"
                  >
                    Danh sách
                  </Button>
                  <div className="grid sm:grid-cols-2 gap-3 flex-1 min-w-0">
                    <Input
                      label="Tên CV *"
                      value={cvForm.title}
                      onChange={(e) => {
                        const next = { ...cvForm, title: e.target.value };
                        setCvForm(next);
                        autoSaveCVForm(next);
                      }}
                      placeholder="Ví dụ: CV Java Developer"
                      error={errors.title}
                      maxLength={200}
                    />
                    <div className="w-full space-y-1.5 relative" ref={targetPositionRef}>
                      <label className="block text-sm font-medium text-foreground">
                        Vị trí ứng tuyển / Chức danh
                      </label>
                      <div className="relative">
                        <input
                          type="text"
                          value={cvForm.targetPosition || ""}
                          onFocus={() => setIsTargetPositionOpen(true)}
                          onChange={(e) => {
                            const next = { ...cvForm, targetPosition: e.target.value };
                            setCvForm(next);
                            setIsTargetPositionOpen(true);
                            autoSaveCVForm(next);
                          }}
                          placeholder="Ví dụ: Java Developer..."
                          maxLength={200}
                          className="w-full rounded-lg border border-border bg-surface pl-3 pr-14 py-2 text-sm text-foreground outline-none focus:border-primary focus:ring-2 focus:ring-primary/20"
                        />
                        <div className="absolute inset-y-0 right-2 flex items-center gap-1">
                          {cvForm.targetPosition && (
                            <button
                              type="button"
                              onClick={() => {
                                const next = { ...cvForm, targetPosition: "" };
                                setCvForm(next);
                                setIsTargetPositionOpen(true);
                                autoSaveCVForm(next);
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
                            title="Gợi ý vị trí"
                          >
                            <ChevronDown className={`h-4 w-4 transition-transform ${isTargetPositionOpen ? "rotate-180" : ""}`} />
                          </button>
                        </div>
                      </div>
                      {isTargetPositionOpen && (
                        <div className="absolute z-30 mt-1 w-full rounded-lg border border-border bg-surface shadow-lg max-h-56 overflow-y-auto py-1">
                          {filteredTargetPositions.length === 0 ? (
                            <p className="px-3 py-2 text-xs text-muted">
                              {eligibleJobsError
                                ? "Không tải được gợi ý việc làm — bạn có thể nhập trực tiếp chức danh."
                                : "Bạn có thể giữ nguyên chức danh vừa nhập."}
                            </p>
                          ) : (
                            filteredTargetPositions.map((pos) => {
                              const isSelected = pos.toLowerCase() === (cvForm.targetPosition || "").trim().toLowerCase();
                              return (
                                <button
                                  key={pos}
                                  type="button"
                                  onClick={() => {
                                    const next = { ...cvForm, targetPosition: pos };
                                    setCvForm(next);
                                    setIsTargetPositionOpen(false);
                                    if (editingCV?.id) {
                                      updateCVMutation.mutate({
                                        cvId: editingCV.id,
                                        data: {
                                          title: next.title.trim() || editingCV.title,
                                          targetPosition: pos,
                                          template: next.template || "RIKKEI_STANDARD",
                                          isPublic: Boolean(next.isPublic),
                                        },
                                      });
                                    }
                                  }}
                                  className={`w-full text-left px-3 py-2 text-sm flex items-center justify-between ${
                                    isSelected ? "bg-primary/10 text-primary font-medium" : "text-foreground hover:bg-slate-100"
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
                    </div>
                  </div>
                </div>

                {/* Actions: Public Toggle + Xem trước + Lưu CV + Tải PDF */}
                <div className="flex flex-wrap items-center gap-2.5 shrink-0">
                  <label className="inline-flex items-center gap-2 px-3 py-2 rounded-lg border border-border bg-background/60 cursor-pointer text-sm">
                    <input
                      type="checkbox"
                      checked={Boolean(cvForm.isPublic)}
                      onChange={(e) => {
                        const checked = e.target.checked;
                        const next = { ...cvForm, isPublic: checked };
                        setCvForm(next);
                        if (editingCV?.id) {
                          setEditingCV((prev) => (prev ? { ...prev, isPublic: checked } : null));
                          updateCVMutation.mutate({
                            cvId: editingCV.id,
                            data: { isPublic: checked },
                          });
                        }
                      }}
                      className="h-4 w-4 rounded border-border text-primary focus:ring-primary"
                    />
                    <span className="font-medium text-foreground">Công khai (QR)</span>
                  </label>

                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    leftIcon={<Eye className="h-4 w-4" />}
                    onClick={handleSaveAndPreview}
                    isLoading={createCVMutation.isPending}
                  >
                    Xem trước
                  </Button>

                  <Button
                    type="button"
                    variant="primary"
                    size="sm"
                    leftIcon={<Save className="h-4 w-4" />}
                    onClick={handleSaveCV}
                    isLoading={createCVMutation.isPending || updateCVMutation.isPending}
                  >
                    {editingCV ? "Lưu CV" : "Tạo & Lưu CV"}
                  </Button>

                  {editingCV && (
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      leftIcon={<Download className="h-4 w-4" />}
                      onClick={() => handleGenerateAndDownloadPDF(editingCV)}
                      isLoading={generatingPDF?.cvId === editingCV.id || downloadPrivatePdfMutation.isPending}
                    >
                      Tải PDF
                    </Button>
                  )}
                </div>
              </div>
              {errors.form && <p className="text-xs text-danger font-medium mt-2">{errors.form}</p>}
            </CardContent>
          </Card>

          {/* 2 Column TopCV Workspace: Left "Bố cục CV" / Item Picker (5 cols) + Right Live TopCV A4 Preview (7 cols) */}
          <div className="grid lg:grid-cols-12 gap-6 items-start">
            {/* Left Panel */}
            <div className="lg:col-span-5 space-y-4">
              {editingSection && editingCV ? (
                <Card>
                  <CardHeader className="pb-3 border-b border-border">
                    <div className="flex items-center justify-between gap-2">
                      <div>
                        <CardTitle className="text-base">
                          Chỉnh sửa mục: {getSectionLabel(sectionForm.sectionType)}
                        </CardTitle>
                        <CardDescription className="text-xs">
                          Chọn nội dung từ hồ sơ cá nhân để hiển thị trên CV TopCV
                        </CardDescription>
                      </div>
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        onClick={closeSectionModal}
                        leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                      >
                        Bố cục
                      </Button>
                    </div>
                  </CardHeader>
                  <CardContent className="pt-4 space-y-4">
                    <label className="flex items-center gap-2.5 p-2.5 rounded-lg bg-background/60 border border-border cursor-pointer">
                      <input
                        type="checkbox"
                        checked={sectionForm.included ?? true}
                        onChange={(e) => {
                          const checked = e.target.checked;
                          const next = { ...sectionForm, included: checked };
                          setSectionForm(next);
                          upsertSectionMutation.mutate({
                            cvId: editingCV.id,
                            data: next,
                            keepOpen: true,
                          });
                        }}
                        className="h-4 w-4 rounded border-border text-primary focus:ring-primary"
                      />
                      <span className="text-sm font-medium text-foreground">
                        Hiển thị mục này trên CV
                      </span>
                    </label>

                    {sectionForm.sectionType === "SUMMARY" ? (
                      <div className="space-y-3 p-3.5 rounded-lg border border-border bg-background/60">
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-xs font-semibold text-foreground">
                            Nội dung Mục tiêu nghề nghiệp (từ Hồ sơ)
                          </span>
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            leftIcon={<Sparkles className="h-3.5 w-3.5 text-primary" />}
                            onClick={() =>
                              setAiDraftTarget({
                                cvId: editingCV.id,
                                section: "SUMMARY",
                                sectionTitle: "Mục tiêu nghề nghiệp",
                                currentText: profileData?.data?.summary || "",
                              })
                            }
                          >
                            AI viết giúp
                          </Button>
                        </div>
                        <p className="text-xs text-foreground/80 whitespace-pre-wrap leading-relaxed">
                          {profileData?.data?.summary?.trim() || "Chưa có mục tiêu nghề nghiệp trong hồ sơ."}
                        </p>
                        <Link
                          to="/candidate/profile"
                          className="inline-flex items-center gap-1 text-xs text-primary hover:underline font-medium"
                        >
                          Cập nhật trong Hồ sơ cá nhân →
                        </Link>
                      </div>
                    ) : (
                      <div className="space-y-2">
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-sm font-medium text-foreground">Chọn mục từ hồ sơ</span>
                          <div className="flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => {
                                const allIds = getAvailableItems(sectionForm.sectionType).map((i: any) =>
                                  String(i.id || i.skillId)
                                );
                                updateSectionItems(sectionForm.sectionType, allIds);
                              }}
                              className="text-xs text-primary hover:underline font-medium"
                            >
                              Chọn tất cả
                            </button>
                            <span className="text-muted text-xs">•</span>
                            <button
                              type="button"
                              onClick={() => updateSectionItems(sectionForm.sectionType, [])}
                              className="text-xs text-muted hover:text-foreground"
                            >
                              Bỏ chọn
                            </button>
                          </div>
                        </div>

                        <div className="border border-border rounded-lg bg-surface max-h-80 overflow-y-auto p-2 space-y-1">
                          {(() => {
                            const availableItems = getAvailableItems(sectionForm.sectionType);
                            if (availableItems.length === 0) {
                              return (
                                <div className="text-center py-8 space-y-2">
                                  <p className="text-sm text-muted">
                                    Chưa có dữ liệu cho mục này trong hồ sơ.
                                  </p>
                                  <Link
                                    to="/candidate/profile"
                                    className="inline-block text-xs text-primary hover:underline font-medium"
                                  >
                                    Đi tới Hồ sơ cá nhân để bổ sung →
                                  </Link>
                                </div>
                              );
                            }
                            return availableItems.map((item: any) => {
                              const itemId = String(item.id || item.skillId);
                              const displayName = getItemDisplayName(sectionForm.sectionType, item);
                              const subtitle = getItemSubtitle(sectionForm.sectionType, item);
                              const selected = isItemSelected(sectionForm.sectionType, itemId);
                              return (
                                <label
                                  key={itemId}
                                  className="flex items-center gap-2.5 p-2 hover:bg-slate-100 rounded cursor-pointer transition-colors"
                                >
                                  <input
                                    type="checkbox"
                                    checked={selected}
                                    onChange={() => toggleItemSelection(sectionForm.sectionType, itemId)}
                                    className="h-4 w-4 rounded border-border text-primary focus:ring-primary shrink-0"
                                  />
                                  <div className="flex-1 min-w-0">
                                    <p className="text-sm font-medium text-foreground truncate">{displayName}</p>
                                    {subtitle && <p className="text-xs text-muted truncate">{subtitle}</p>}
                                  </div>
                                  {sectionForm.sectionType === "PROJECTS" && (
                                    <Button
                                      type="button"
                                      variant="outline"
                                      size="sm"
                                      className="shrink-0 gap-1"
                                      leftIcon={<Sparkles className="h-3 w-3 text-primary" />}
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
                                      AI
                                    </Button>
                                  )}
                                  {sectionForm.sectionType === "SKILLS" && (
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
                            });
                          })()}
                        </div>
                      </div>
                    )}

                    {sectionErrors.form && <p className="text-xs text-danger font-medium">{sectionErrors.form}</p>}
                    <div className="flex items-center justify-between pt-2 border-t border-border">
                      <span className="text-xs text-muted flex items-center gap-1">
                        {upsertSectionMutation.isPending ? (
                          <>
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                            Đang lưu...
                          </>
                        ) : (
                          "Tự động lưu và cập nhật xem trước"
                        )}
                      </span>
                      <Button type="button" variant="primary" size="sm" onClick={closeSectionModal}>
                        Xong
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              ) : (
                <Card>
                  <CardHeader className="pb-3 border-b border-border">
                    <CardTitle className="flex items-center gap-2 text-base">
                      <LayoutDashboard className="h-4 w-4 text-primary" />
                      <span>Bố cục CV (TopCV)</span>
                    </CardTitle>
                    <CardDescription className="text-xs">
                      {editingCV
                        ? "Kéo thả để sắp xếp trong từng cột, click để chọn nội dung từ hồ sơ"
                        : "Nhấn \"Tạo & Lưu CV\" ở thanh trên để lưu CV và tùy chỉnh từng mục"}
                    </CardDescription>
                  </CardHeader>
                  <CardContent className="pt-4 space-y-4">
                    {!editingCV ? (
                      <div className="p-4 rounded-xl bg-primary/5 border border-primary/20 space-y-3">
                        <p className="text-sm font-medium text-foreground">
                          Bản xem trước bên phải đang tổng hợp dữ liệu trực tiếp từ hồ sơ của bạn.
                        </p>
                        <p className="text-xs text-muted">
                          Khi nhấn <strong>Tạo &amp; Lưu CV</strong>, hệ thống tự động tạo đủ 6 mục chuẩn TopCV (Mục tiêu nghề nghiệp, Học vấn, Kỹ năng, Thực tập, Chứng chỉ, Dự án) để bạn tinh chỉnh, chia sẻ QR và xuất PDF.
                        </p>
                        <Button
                          type="button"
                          variant="primary"
                          size="sm"
                          leftIcon={<Save className="h-4 w-4" />}
                          onClick={handleSaveCV}
                          isLoading={createCVMutation.isPending}
                        >
                          Tạo &amp; Lưu CV ngay
                        </Button>
                      </div>
                    ) : (
                      <>
                        {/* Fixed TopCV Profile / Contact block with Avatar Editor */}
                        <div className="space-y-3">
                          <div className="p-3 rounded-lg bg-[#463532]/5 border border-[#463532]/20 flex items-center justify-between gap-3">
                            <div className="flex items-center gap-2.5 min-w-0">
                              <div className="p-2 rounded-full bg-[#463532] text-white shrink-0">
                                <User className="h-4 w-4" />
                              </div>
                              <div className="min-w-0">
                                <p className="text-xs font-semibold text-foreground truncate">
                                  Ảnh đại diện &amp; Thông tin cá nhân
                                </p>
                                <p className="text-[11px] text-muted truncate">
                                  {fallbackHeader.fullName || "Chưa có họ tên"} • {fallbackHeader.email || "Chưa có email"}
                                </p>
                              </div>
                            </div>
                            <Link
                              to="/candidate/profile"
                              className="text-xs text-primary hover:underline font-medium shrink-0"
                            >
                              Sửa hồ sơ
                            </Link>
                          </div>

                          {/* Avatar Editor */}
                          <CVAvatarEditor
                            cvId={editingCV.id}
                            currentAvatarUrl={
                              previewQueryData?.data?.header?.avatarUrl ??
                              editingCV.headerOverride?.avatarUrl ??
                              fallbackHeader.avatarUrl
                            }
                            isUsingCustomAvatar={
                              editingCV.headerOverride?.avatarUrl !== undefined &&
                              editingCV.headerOverride?.avatarUrl !== null
                            }
                            fullName={fallbackHeader.fullName}
                            onAvatarChange={handleAvatarChange}
                          />

                        </div>

                        {/* TopCV 2-Column Layout Blocks */}
                        <div className="grid grid-cols-1 gap-4">
                          {/* Left Sidebar Column Sections */}
                          <div className="p-3 rounded-xl bg-background/60 border border-border space-y-2.5">
                            <div className="flex items-center justify-between">
                              <span className="text-xs font-bold uppercase tracking-wider text-[#463532]">
                                Cột trái (Sidebar nâu)
                              </span>
                              <span className="text-[11px] text-muted">Học vấn, Kỹ năng</span>
                            </div>
                            {leftColumnSections.length === 0 ? (
                              <p className="text-xs text-muted py-2 text-center">
                                Chưa có mục nào ở cột trái
                              </p>
                            ) : (
                              <DndContext
                                sensors={sensors}
                                collisionDetection={closestCenter}
                                onDragEnd={(e) => handleColumnDragEnd("left", e)}
                              >
                                <SortableContext
                                  items={leftColumnSections.map((s) => s.id)}
                                  strategy={verticalListSortingStrategy}
                                >
                                  <div className="space-y-2">
                                    {leftColumnSections.map((section) => (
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
                            )}
                          </div>

                          {/* Right Main Column Sections */}
                          <div className="p-3 rounded-xl bg-background/60 border border-border space-y-2.5">
                            <div className="flex items-center justify-between">
                              <span className="text-xs font-bold uppercase tracking-wider text-[#55403E]">
                                Cột phải (Nội dung chính)
                              </span>
                              <span className="text-[11px] text-muted">Mục tiêu, Thực tập, Chứng chỉ, Dự án</span>
                            </div>
                            {rightColumnSections.length === 0 ? (
                              <p className="text-xs text-muted py-2 text-center">
                                Chưa có mục nào ở cột phải
                              </p>
                            ) : (
                              <DndContext
                                sensors={sensors}
                                collisionDetection={closestCenter}
                                onDragEnd={(e) => handleColumnDragEnd("right", e)}
                              >
                                <SortableContext
                                  items={rightColumnSections.map((s) => s.id)}
                                  strategy={verticalListSortingStrategy}
                                >
                                  <div className="space-y-2">
                                    {rightColumnSections.map((section) => (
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
                            )}
                          </div>
                        </div>

                        {/* Unused Sections ("Mục chưa sử dụng" like TopCV) */}
                        {unusedSectionTypes.length > 0 && (
                          <div className="p-3 rounded-xl border border-dashed border-border bg-background/60 space-y-2">
                            <p className="text-xs font-semibold uppercase tracking-wider text-muted text-center">
                              Mục chưa sử dụng
                            </p>
                            <div className="grid grid-cols-2 gap-2">
                              {unusedSectionTypes.map((meta) => (
                                <button
                                  key={meta.type}
                                  type="button"
                                  onClick={() => openSectionModal(undefined, editingCV, meta.type)}
                                  className="flex items-center gap-2 p-2.5 rounded-lg border border-border bg-surface hover:border-primary/60 hover:bg-primary/5 text-left transition-colors"
                                >
                                  <Plus className="h-3.5 w-3.5 text-primary shrink-0" />
                                  <span className="text-xs font-medium text-foreground truncate">{meta.label}</span>
                                </button>
                              ))}
                            </div>
                          </div>
                        )}
                      </>
                    )}
                  </CardContent>
                </Card>
              )}
            </div>

            {/* Right Panel: Live TopCV A4 Preview */}
            <div className="lg:col-span-7">
              <A4Preview
                title={cvForm.title || editingCV?.title || "CV TopCV"}
                targetPosition={cvForm.targetPosition || editingCV?.targetPosition}
                header={previewQueryData?.data?.header || fallbackHeader}
                sections={editingCV ? (previewQueryData?.data?.sections || []) : draftLiveSections}
                publicToken={editingCV?.publicToken}
                isPublic={editingCV?.isPublic ?? cvForm.isPublic}
                publicBaseUrl={publicBaseUrl}
                onSectionClick={
                  editingCV
                    ? (sectionType) => {
                        const sec = editingCV.sections?.find((s) => s.sectionType === sectionType);
                        openSectionModal(sec, editingCV, sec ? undefined : sectionType);
                      }
                    : undefined
                }
              />
            </div>
          </div>
        </div>
      )}

      {/* Preview View ("Xem CV vừa tạo") */}
      {activeTab === "preview" && selectedCVForPreview && (
        <div className="space-y-6">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-surface p-4 rounded-xl border border-border shadow-2xs">
            <div className="flex items-center gap-3 min-w-0">
              <Button variant="ghost" size="sm" onClick={closePreview} leftIcon={<ChevronLeft className="h-4 w-4" />}>
                Danh sách
              </Button>
              <div className="min-w-0">
                <h2 className="text-lg font-bold text-foreground truncate">{selectedCVForPreview.title}</h2>
                {selectedCVForPreview.targetPosition && (
                  <p className="text-xs text-muted truncate">{selectedCVForPreview.targetPosition}</p>
                )}
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2 shrink-0">
              <Button
                type="button"
                variant={selectedCVForPreview.isPublic ? "outline" : "primary"}
                size="sm"
                leftIcon={selectedCVForPreview.isPublic ? <Eye className="h-4 w-4 text-emerald-600" /> : <EyeOff className="h-4 w-4" />}
                onClick={() => {
                  const nextVal = !selectedCVForPreview.isPublic;
                  updateCVMutation.mutate(
                    { cvId: selectedCVForPreview.id, data: { isPublic: nextVal } },
                    {
                      onSuccess: () => {
                        toast.success(nextVal ? "Đã bật công khai CV (có thể quét QR)" : "Đã chuyển CV sang riêng tư");
                      },
                    }
                  );
                }}
                isLoading={updateCVMutation.isPending}
              >
                {selectedCVForPreview.isPublic ? "Đang công khai" : "Bật công khai (QR)"}
              </Button>

              <Button
                type="button"
                variant="outline"
                size="sm"
                leftIcon={<Edit2 className="h-4 w-4" />}
                onClick={() => openCVModal(selectedCVForPreview)}
              >
                Chỉnh sửa
              </Button>

              <Button
                type="button"
                variant="primary"
                size="sm"
                leftIcon={<Download className="h-4 w-4" />}
                onClick={() => handleGenerateAndDownloadPDF(selectedCVForPreview)}
                isLoading={
                  generatingPDF?.cvId === selectedCVForPreview.id || downloadPrivatePdfMutation.isPending
                }
              >
                Tải file PDF
              </Button>
            </div>
          </div>

          {/* TopCV A4 Document Preview */}
          <div className="bg-slate-200/70 rounded-xl p-4 sm:p-8 overflow-x-auto flex justify-center">
            {previewLoading ? (
              <div className="py-24 flex flex-col items-center gap-3 text-muted">
                <Loader2 className="h-8 w-8 animate-spin text-primary" />
                <span className="text-sm">Đang tải bản xem trước CV TopCV...</span>
              </div>
            ) : (
              <TopCVTemplate
                title={selectedCVForPreview.title}
                targetPosition={selectedCVForPreview.targetPosition}
                header={previewQueryData?.data?.header || fallbackHeader}
                sections={previewQueryData?.data?.sections || []}
                publicToken={selectedCVForPreview.publicToken}
                isPublic={selectedCVForPreview.isPublic}
                publicBaseUrl={publicBaseUrl}
              />
            )}
          </div>

          {/* QR Share Panel */}
          <Card className={selectedCVForPreview.isPublic ? "bg-primary/5 border-primary/20" : "bg-amber-50/60 border-amber-200"}>
            <CardContent className="p-4">
              <div className="flex flex-col sm:flex-row items-center justify-between gap-4">
                <div className="flex items-center gap-4">
                  <div className="p-2 bg-surface rounded-lg border border-border shrink-0">
                    <QRCodeSVG
                      value={`${publicBaseUrl}/p/${selectedCVForPreview.publicToken}`}
                      size={72}
                      level="M"
                    />
                  </div>
                  <div>
                    <p className="font-semibold text-foreground text-sm">
                      {selectedCVForPreview.isPublic
                        ? "Link & Mã QR công khai (Quét để xem CV PDF)"
                        : "CV đang ở chế độ Riêng tư"}
                    </p>
                    <p className="text-xs text-muted truncate max-w-md mt-0.5">
                      {publicBaseUrl}/p/{selectedCVForPreview.publicToken}
                    </p>
                    {!selectedCVForPreview.isPublic && (
                      <p className="text-xs text-amber-700 mt-1">
                        Hãy nhấn "Bật công khai (QR)" phía trên để nhà tuyển dụng quét mã QR và xem CV dưới dạng PDF.
                      </p>
                    )}
                  </div>
                </div>
                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    leftIcon={<Copy className="h-4 w-4" />}
                    onClick={() => handleCopyPublicUrl(`${publicBaseUrl}/p/${selectedCVForPreview.publicToken}`)}
                  >
                    {copiedPublicUrl === `${publicBaseUrl}/p/${selectedCVForPreview.publicToken}`
                      ? "Đã sao chép"
                      : "Sao chép link"}
                  </Button>
                  {selectedCVForPreview.isPublic && (
                    <Button
                      type="button"
                      variant="primary"
                      size="sm"
                      leftIcon={<QrCode className="h-4 w-4" />}
                      onClick={() => window.open(`${publicBaseUrl}/p/${selectedCVForPreview.publicToken}`, "_blank", "noopener,noreferrer")}
                    >
                      Mở trang xem QR (PDF)
                    </Button>
                  )}
                </div>
              </div>
            </CardContent>
          </Card>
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

      <ConfirmDialog
        isOpen={deleteCVConfirm.isOpen}
        onClose={() => setDeleteCVConfirm({ cv: null, isOpen: false })}
        onConfirm={handleConfirmDeleteCV}
        title="Xóa CV"
        description={
          deleteCVConfirm.cv
            ? `Bạn có chắc chắn muốn xóa CV "${deleteCVConfirm.cv.title}"? Hành động này không thể hoàn tác.`
            : "Bạn có chắc chắn muốn xóa CV này? Hành động này không thể hoàn tác."
        }
        confirmText="Xóa"
        cancelText="Hủy"
        variant="danger"
        isLoading={deleteCVMutation.isPending}
      />

      <ConfirmDialog
        isOpen={deleteSectionConfirm.isOpen}
        onClose={() => setDeleteSectionConfirm({ cvId: "", sectionType: null, isOpen: false })}
        onConfirm={handleConfirmDeleteSection}
        title="Xóa mục khỏi CV"
        description="Mục này sẽ được chuyển về danh sách Mục chưa sử dụng."
        confirmText="Xóa"
        cancelText="Hủy"
        variant="danger"
        isLoading={deleteSectionMutation.isPending}
      />

      <Modal
        isOpen={!!addingSectionForCV}
        onClose={() => setAddingSectionForCV(null)}
        title="Chọn mục để thêm vào CV"
        description="Chọn mục bạn muốn đưa vào bố cục TopCV"
        size="sm"
      >
        <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
          {SECTION_TYPES.map(({ type, label, icon, description }) => (
            <button
              key={type}
              type="button"
              onClick={() => handleSelectSectionType(type)}
              className="p-4 rounded-lg border border-border hover:border-primary/50 hover:bg-primary/5 transition-colors text-left flex flex-col items-center gap-2"
            >
              <div className="p-3 rounded-lg bg-primary/10 text-primary">{icon}</div>
              <span className="font-medium text-foreground text-sm text-center">{label}</span>
              <span className="text-xs text-muted text-center">{description}</span>
            </button>
          ))}
        </div>
      </Modal>
    </div>
  );
}
