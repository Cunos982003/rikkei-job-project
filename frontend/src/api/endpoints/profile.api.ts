
import { api } from "../client";
import type { ApiResponse } from "../types/api";
import type {
  MentorEvaluation,
  Internship,
} from "../types/evaluation";

// ===== HS-03 Portfolio Types =====

export type PortfolioSource = "PM" | "SELF" | "IOC" | "MANUAL";

export interface PortfolioMedia {
  id: string;
  url: string;
  mediaType: "IMAGE";
  sortOrder: number;
}

export interface PortfolioProject {
  id: string;
  name: string;
  role?: string;
  description?: string;
  techStack?: string;
  repoUrl?: string;
  demoUrl?: string;
  startDate?: string;
  endDate?: string;
  visible: boolean;
  sortOrder: number;
  internshipId?: string;
  source: PortfolioSource;
  sourceRef: string;
  media: PortfolioMedia[];
}

export interface CreatePortfolioProjectRequest {
  name: string;
  role?: string;
  description?: string;
  techStack?: string;
  repoUrl?: string;
  demoUrl?: string;
  startDate?: string;
  endDate?: string;
  visible?: boolean;
  sortOrder?: number;
}

export type UpdatePortfolioProjectRequest = CreatePortfolioProjectRequest;

export interface ReorderPortfolioProjectsRequest {
  projectIds: string[];
}

export interface ReorderPortfolioMediaRequest {
  mediaIds: string[];
}

export interface UploadPortfolioMediaResponse {
  id: string;
  url: string;
  mediaType: "IMAGE";
  sortOrder: number;
}

export interface SkillEvidenceItem {
  id: string;
  source: string;
  sourceRef?: string;
  title: string;
  score: number;
  recordedAt: string;
  verified: boolean;
}

export interface SkillProfileItem {
  skillId: string;
  skillCode: string;
  skillName: string;
  group: string;
  verifiedScore: number | null;
  selfScore: number | null;
  level: string;
  evidences: SkillEvidenceItem[];
}

export interface BadgeSummaryItem {
  id: string;
  code: string;
  name: string;
  icon: string;
  ruleDescription: string;
  ruleJson?: string | null;
  granted: boolean;
  grantedType?: string | null;
  grantedAt?: string | null;
  revokedAt?: string | null;
  grantReason?: string | null;
  revokeReason?: string | null;
}

export interface SourceContributionItem {
  source: string;
  score: number;
  sourceWeight: number;
  effectiveSharePercent: number;
  evidenceCount: number;
}

export interface SkillCompetencyItem {
  skillId: string;
  skillCode: string;
  skillName: string;
  group: string;
  verifiedScore: number | null;
  selfScore: number | null;
  level: string;
  manuallyAdjusted: boolean;
  adjustmentReason?: string | null;
  adjustedAt?: string | null;
  contributions: SourceContributionItem[];
}

export interface CompetencyProfileData {
  userId: string;
  overallScore: number;
  level: string;
  verifiedSkillCount: number;
  updatedAt?: string | null;
  badges: BadgeSummaryItem[];
  skills: SkillCompetencyItem[];
}

/**
 * Khớp EducationDto của profile-service.
 */
export interface EducationItem {
  id?: string;
  userId?: string;
  school: string;
  major: string;
  fromDate: string;
  toDate?: string;
  gpa?: number;
  note?: string;
}

/**
 * Khớp CertificateDto của profile-service.
 */
export interface CertificateItem {
  id?: string;
  userId?: string;
  name: string;
  issuer: string;
  issuedAt: string;
  expiresAt?: string;
  fileUrl?: string;
  fileType?: string;
}

export type Visibility =
  | "PRIVATE"
  | "PENDING"
  | "PUBLIC"
  | "REJECTED"
  | "RECRUITER";

export type ReviewAction = "SUBMIT" | "APPROVE" | "REJECT" | "WITHDRAW";

/**
 * Khớp ReviewHistoryItemDto của profile-service (HS-05).
 */
export interface ReviewHistoryItem {
  id: string;
  action: ReviewAction;
  reason?: string | null;
  actorId: string;
  createdAt: string;
}

/**
 * Khớp CandidateProfile entity của profile-service.
 * Các trường đồng bộ từ LMS (fullName, email, program, classCode, courseName)
 * do backend quản lý, không gửi lên khi cập nhật.
 */
export interface CandidateProfile {
  userId: string;
  fullName?: string;
  dob?: string;
  gender?: string;
  phone?: string;
  email?: string;
  address?: string;
  avatarUrl?: string;
  headline?: string;
  summary?: string;
  program?: string;
  classCode?: string;
  courseName?: string;
  visibility?: Visibility;
  updatedAt?: string;
}

/**
 * Khớp SelfSkillDto của profile-service.
 */
export interface SelfSkillItem {
  skillId: string;
  selfScore: number;
}

// ===== HS-06 Staff Profile Review Types =====

/**
 * Staff preview profile - full profile with masked contact info
 */
export interface StaffPreviewProfile {
  userId: string;
  fullName?: string;
  email?: string;
  phone?: string;
  maskedEmail?: string;
  maskedPhone?: string;
  dob?: string;
  gender?: string;
  address?: string;
  avatarUrl?: string;
  headline?: string;
  summary?: string;
  program?: string;
  classCode?: string;
  courseName?: string;
  visibility?: Visibility;
  consentAt?: string;
  consentWithdrawnAt?: string;
  updatedAt?: string;
  skills: StaffSkillProfileItem[];
  educations: StaffEducationItem[];
  certificates: StaffCertificateItem[];
  reviewHistory: StaffReviewHistoryItem[];
  rejectionCount: number;
}

export interface StaffSkillProfileItem {
  skillId: string;
  skillCode: string;
  skillName: string;
  group: string;
  verifiedScore: number | null;
  selfScore: number | null;
  level: string;
  evidences: StaffSkillEvidenceItem[];
}

export interface StaffSkillEvidenceItem {
  source: string;
  sourceRef?: string;
  title: string;
  score: number;
  recordedAt: string;
  verified: boolean;
}

export interface StaffEducationItem {
  id?: string;
  school: string;
  major: string;
  fromDate?: string;
  toDate?: string;
  gpa?: number;
  note?: string;
}

export interface StaffCertificateItem {
  id?: string;
  name: string;
  issuer: string;
  issuedAt?: string;
  expiresAt?: string;
  fileUrl?: string;
  fileType?: string;
}

export interface StaffReviewHistoryItem {
  id: string;
  action: ReviewAction;
  reason?: string | null;
  actorId: string;
  createdAt: string;
}

/**
 * Enhanced PendingReviewDto for staff queue
 */
export interface StaffPendingReview {
  userId: string;
  fullName?: string;
  email?: string;
  headline?: string;
  avatarUrl?: string;
  classCode?: string;
  submittedAt?: string;
  rejectionCount: number;
}

/**
 * Request for editing self-declared fields
 */
export interface StaffEditSelfDeclaredRequest {
  field: "HEADLINE" | "SUMMARY" | "SELF_SKILLS";
  value: string;
  reason: string;
}

export interface StaffEditSelfDeclaredResponse {
  userId: string;
  field: "HEADLINE" | "SUMMARY" | "SELF_SKILLS";
  oldValue: string;
  newValue: string;
}

/**
 * Query params for staff profile reviews
 */
export interface StaffProfileReviewsParams {
  status?: Visibility;
  q?: string;
  classCode?: string;
  page?: number;
  size?: number;
}

/**
 * Endpoints hồ sơ năng lực ứng viên (profile-service :8082 hoặc Mock :9000)
 */
export const profileApi = {
  /**
   * Lấy danh sách kỹ năng của chính mình (Candidate)
   */
  getMySkills(): Promise<ApiResponse<SkillProfileItem[]>> {
    return api.get<SkillProfileItem[]>("/profiles/me/skills", {
      silentError: true,
    });
  },

  /**
   * Lấy danh sách kỹ năng của ứng viên khác (nếu đã công khai)
   */
  getUserSkills(userId: string): Promise<ApiResponse<SkillProfileItem[]>> {
    return api.get<SkillProfileItem[]>(`/profiles/${userId}/skills`);
  },

  /**
   * Lấy chỉ số năng lực tổng hợp, huy hiệu và đóng góp theo nguồn của chính mình (DG-03)
   */
  getMyCompetency(): Promise<ApiResponse<CompetencyProfileData>> {
    return api.get<CompetencyProfileData>("/profiles/me/competency", {
      silentError: true,
    });
  },

  /**
   * Lấy chỉ số năng lực tổng hợp của ứng viên khác (nếu được phép xem) (DG-03)
   */
  getUserCompetency(userId: string): Promise<ApiResponse<CompetencyProfileData>> {
    return api.get<CompetencyProfileData>(`/profiles/${userId}/competency`, {
      silentError: true,
    });
  },

  /**
   * Lấy danh sách huy hiệu của chính mình (DG-03)
   */
  getMyBadges(): Promise<ApiResponse<BadgeSummaryItem[]>> {
    return api.get<BadgeSummaryItem[]>("/profiles/me/badges", {
      silentError: true,
    });
  },

  /**
   * Lấy danh sách huy hiệu của ứng viên khác (DG-03)
   */
  getUserBadges(userId: string): Promise<ApiResponse<BadgeSummaryItem[]>> {
    return api.get<BadgeSummaryItem[]>(`/profiles/${userId}/badges`, {
      silentError: true,
    });
  },

  // ===== Thực tập IOC (TT-01) =====

  /**
   * Lấy danh sách thực tập của ứng viên khác.
   */
  getUserInternships(userId: string, silentError = false): Promise<ApiResponse<Internship[]>> {
    return api.get<Internship[]>(`/profiles/${userId}/internships`, silentError ? { silentError: true } : undefined);
  },

  /**
   * Lấy chi tiết 1 đợt thực tập IOC theo internshipId (TT-03).
   */
  getInternshipDetail(userId: string, internshipId: string): Promise<ApiResponse<Internship & {
    acceptedTasksCount?: number;
    averageScore?: number | null;
    mentorComment?: string | null;
    status?: string;
    weeklyTasks?: Array<{ week: string; weekIndex: number; count: number }>;
  }>> {
    return api.get(`/profiles/${userId}/internships/${internshipId}`);
  },

  /**
   * Lấy danh sách thực tập IOC của CV công khai (/p/{token}).
   */
  getPublicInternships(publicToken: string): Promise<ApiResponse<Internship[]>> {
    return api.get<Internship[]>(`/profiles/public/${publicToken}/internships`, { silentError: true });
  },

  /**
   * Lấy danh sách đánh giá của Mentor dành cho ứng viên
   * @param userId ID của ứng viên (hoặc để trống/undefined nếu lấy của chính mình)
   */
  getEvaluations(userId?: string): Promise<ApiResponse<MentorEvaluation[]>> {
    const url = userId
      ? `/profiles/${userId}/evaluations`
      : "/profiles/me/evaluations";

    return api.get<MentorEvaluation[]>(url, { silentError: true });
  },

  // ===== Hồ sơ cá nhân =====

  /**
   * Lấy chi tiết hồ sơ cá nhân (tự tạo từ LMS nếu chưa có)
   */
  getMyProfile(): Promise<ApiResponse<CandidateProfile>> {
    return api.get<CandidateProfile>("/profiles/me", {
      silentError: true,
    });
  },

  /**
   * Cập nhật hồ sơ cá nhân. Backend bỏ qua các trường LMS.
   */
  updateMyProfile(
    data: Partial<CandidateProfile>
  ): Promise<ApiResponse<CandidateProfile>> {
    return api.put<CandidateProfile>("/profiles/me", data);
  },

  // ===== Công khai hồ sơ (HS-05) =====

  /**
   * Gửi hồ sơ cho cán bộ duyệt. Bắt buộc tick đồng ý điều khoản, nếu thiếu backend trả 400.
   * Chỉ gọi được khi hồ sơ đang PRIVATE hoặc REJECTED.
   */
  publishProfile(consent: boolean): Promise<ApiResponse<CandidateProfile>> {
    return api.post<CandidateProfile>("/profiles/me/publish", { consent });
  },

  /**
   * Rút hồ sơ khỏi trạng thái công khai. Có hiệu lực ngay.
   * Chỉ gọi được khi hồ sơ đang PENDING hoặc PUBLIC.
   */
  withdrawProfile(): Promise<ApiResponse<CandidateProfile>> {
    return api.post<CandidateProfile>("/profiles/me/withdraw");
  },

  /**
   * Lịch sử duyệt hồ sơ của chính mình, mới nhất trước.
   */
  getReviewHistory(): Promise<ApiResponse<ReviewHistoryItem[]>> {
    return api.get<ReviewHistoryItem[]>("/profiles/me/review-history");
  },

  // ===== Kỹ năng tự đánh giá (HS-01 skill_evidences, source=SELF) =====

  /**
   * Ghi đè danh sách kỹ năng tự đánh giá trong một lần gọi.
   */
  upsertSelfSkills(skills: SelfSkillItem[]): Promise<ApiResponse<null>> {
    return api.put<null>("/profiles/me/self-skills", skills);
  },

  // ===== Học vấn =====

  getEducations(): Promise<ApiResponse<EducationItem[]>> {
    return api.get<EducationItem[]>("/profiles/me/educations", {
      silentError: true,
    });
  },

  createEducation(
    data: EducationItem
  ): Promise<ApiResponse<EducationItem>> {
    return api.post<EducationItem>("/profiles/me/educations", data);
  },

  updateEducation(
    id: string,
    data: EducationItem
  ): Promise<ApiResponse<EducationItem>> {
    return api.put<EducationItem>(`/profiles/me/educations/${id}`, data);
  },

  deleteEducation(id: string): Promise<ApiResponse<null>> {
    return api.delete<null>(`/profiles/me/educations/${id}`);
  },

  // ===== Chứng chỉ =====

  getCertificates(): Promise<ApiResponse<CertificateItem[]>> {
    return api.get<CertificateItem[]>("/profiles/me/certificates", {
      silentError: true,
    });
  },

  createCertificate(
    data: CertificateItem
  ): Promise<ApiResponse<CertificateItem>> {
    return api.post<CertificateItem>("/profiles/me/certificates", data);
  },

  updateCertificate(
    id: string,
    data: CertificateItem
  ): Promise<ApiResponse<CertificateItem>> {
    return api.put<CertificateItem>(`/profiles/me/certificates/${id}`, data);
  },

  deleteCertificate(id: string): Promise<ApiResponse<null>> {
    return api.delete<null>(`/profiles/me/certificates/${id}`);
  },

  // ===== Tệp đính kèm =====

  /**
   * Tải tệp lên (PDF, JPG, PNG — tối đa 5MB; riêng avatar tối đa 2MB).
   * @returns URL tương đối của tệp đã lưu kèm signedUrl để preview ngay nếu cần
   */
  uploadFile(
    file: File,
    category?: "avatar" | "certificate" | "portfolio"
  ): Promise<ApiResponse<{ url: string; signedUrl?: string }>> {
    const formData = new FormData();
    formData.append("file", file);
    const url = category ? `/files?category=${encodeURIComponent(category)}` : "/files";

    return api.post<{ url: string; signedUrl?: string }>(url, formData);
  },

  /**
   * Xin chữ ký URL tạm thời (15 phút) để trình duyệt tải ảnh/tệp riêng tư qua <img> hoặc mở tab mới.
   */
  signFileUrl(path: string): Promise<ApiResponse<{ url: string }>> {
    return api.get<{ url: string }>("/files/sign", {
      params: { path },
      silentError: true,
    });
  },

  /**
   * Quyền được xóa dữ liệu cá nhân (Right to Erasure - PROF-08).
   */
  eraseMyProfile(): Promise<ApiResponse<null>> {
    return api.delete<null>("/profiles/me/erasure");
  },

  // ===== HS-06 Staff Profile Review =====

  /**
   * Lấy danh sách hồ sơ chờ duyệt cho staff (có filter q, classCode, rejectionCount)
   */
  getStaffProfileReviews(
      params: StaffProfileReviewsParams = {}
  ): Promise<
      ApiResponse<{
        items?: StaffPendingReview[];
        content?: StaffPendingReview[];
        pagination?: {
          page: number;
          size: number;
          totalElements: number;
          totalPages: number;
        };
        totalElements?: number;
        totalPages?: number;
        number?: number;
        size?: number;
      }>
  > {
    const searchParams = new URLSearchParams();

    if (params.status) searchParams.set("status", params.status);
    if (params.q) searchParams.set("q", params.q);
    if (params.classCode) searchParams.set("classCode", params.classCode);
    if (params.page !== undefined) {
      searchParams.set("page", String(params.page));
    }
    if (params.size !== undefined) {
      searchParams.set("size", String(params.size));
    }

    return api.get<{
      items?: StaffPendingReview[];
      content?: StaffPendingReview[];
      pagination?: {
        page: number;
        size: number;
        totalElements: number;
        totalPages: number;
      };
      totalElements?: number;
      totalPages?: number;
      number?: number;
      size?: number;
    }>(`/staff/profile-reviews?${searchParams.toString()}`);
  },

  /**
   * Lấy preview hồ sơ ứng viên cho staff (che email/phone)
   */
  getStaffPreviewProfile(
    userId: string
  ): Promise<ApiResponse<StaffPreviewProfile>> {
    return api.get<StaffPreviewProfile>(`/staff/profiles/${userId}/preview`);
  },

  /**
   * Sửa phần tự khai (headline, summary, self_skills) bởi staff
   */
  editStaffSelfDeclared(
    userId: string,
    data: StaffEditSelfDeclaredRequest
  ): Promise<ApiResponse<StaffEditSelfDeclaredResponse>> {
    return api.put<StaffEditSelfDeclaredResponse>(
      `/staff/profiles/${userId}/self-declared`,
      data
    );
  },

  /**
   * Duyệt hồ sơ ứng viên (PENDING → PUBLIC) - Staff only
   */
  approveProfile(
    userId: string
  ): Promise<ApiResponse<{ userId: string; visibility: string }>> {
    return api.post<{ userId: string; visibility: string }>(
      `/staff/profiles/${userId}/approve`
    );
  },

  /**
   * Trả lại hồ sơ ứng viên (PENDING → REJECTED) - Staff only
   */
  rejectProfile(
    userId: string,
    reason: string
  ): Promise<ApiResponse<{ userId: string; visibility: string }>> {
    return api.post<{ userId: string; visibility: string }>(
      `/staff/profiles/${userId}/reject`,
      { reason }
    );
  },

  // ===== HS-03 Portfolio =====

  /**
   * Lấy danh sách dự án portfolio của chính mình
   */
  getMyPortfolio(): Promise<ApiResponse<PortfolioProject[]>> {
    return api.get<PortfolioProject[]>("/profiles/me/portfolio", { silentError: true });
  },

  /**
   * Lấy danh sách dự án portfolio công khai của người khác
   */
  getUserPortfolio(userId: string): Promise<ApiResponse<PortfolioProject[]>> {
    return api.get<PortfolioProject[]>(`/profiles/${userId}/portfolio`);
  },

  /**
   * Tạo dự án portfolio mới
   */
  createPortfolioProject(
    data: CreatePortfolioProjectRequest
  ): Promise<ApiResponse<PortfolioProject>> {
    return api.post<PortfolioProject>("/profiles/me/portfolio", data);
  },

  /**
   * Cập nhật dự án portfolio
   */
  updatePortfolioProject(
    projectId: string,
    data: UpdatePortfolioProjectRequest
  ): Promise<ApiResponse<PortfolioProject>> {
    return api.put<PortfolioProject>(`/profiles/me/portfolio/${projectId}`, data);
  },

  /**
   * Xóa dự án portfolio (không thể xóa dự án IOC)
   */
  deletePortfolioProject(projectId: string): Promise<ApiResponse<null>> {
    return api.delete<null>(`/profiles/me/portfolio/${projectId}`);
  },

  /**
   * Sắp xếp lại thứ tự dự án portfolio
   */
  reorderPortfolioProjects(
    data: ReorderPortfolioProjectsRequest
  ): Promise<ApiResponse<PortfolioProject[]>> {
    return api.put<PortfolioProject[]>("/profiles/me/portfolio/order", data);
  },

  /**
   * Tải lên ảnh cho dự án portfolio (JPG/PNG, tối đa 5MB, tối đa 6 ảnh/dự án)
   */
  uploadPortfolioMedia(
    projectId: string,
    file: File
  ): Promise<ApiResponse<UploadPortfolioMediaResponse>> {
    const formData = new FormData();
    formData.append("file", file);
    return api.post<UploadPortfolioMediaResponse>(
      `/profiles/me/portfolio/${projectId}/media`,
      formData
    );
  },

  /**
   * Sắp xếp lại thứ tự ảnh trong dự án portfolio
   */
  reorderPortfolioMedia(
    projectId: string,
    data: ReorderPortfolioMediaRequest
  ): Promise<ApiResponse<null>> {
    return api.put<null>(
      `/profiles/me/portfolio/${projectId}/media/order`,
      data
    );
  },

  /**
   * Xóa ảnh khỏi dự án portfolio
   */
  deletePortfolioMedia(
    projectId: string,
    mediaId: string
  ): Promise<ApiResponse<null>> {
    return api.delete<null>(
      `/profiles/me/portfolio/${projectId}/media/${mediaId}`
    );
  },
};

// ===== HS-04 CV Types =====

export type SectionType =
  | 'SUMMARY'
  | 'SKILLS'
  | 'EDUCATION'
  | 'PROJECTS'
  | 'CERTIFICATES'
  | 'INTERNSHIP'
  | 'BADGES';

export interface CVSectionDto {
  id: string;
  sectionType: SectionType;
  itemIds: string[];
  included: boolean;
  sortOrder: number;
}

export interface CV {
  id: string;
  title: string;
  targetPosition?: string;
  template?: string;
  publicToken: string;
  isPublic: boolean;
  pdfUrl?: string;
  headerOverride?: ProfileHeader | null;
  createdAt: string;
  updatedAt: string;
  sections: CVSectionDto[];
}

export interface CreateCVRequest {
  title: string;
  targetPosition?: string;
  template?: string;
  isPublic?: boolean;
}

export interface UpdateCVRequest {
  title?: string;
  targetPosition?: string;
  template?: string;
  isPublic?: boolean;
  headerOverride?: ProfileHeader;
  clearHeaderOverride?: boolean;
}

export interface UpdateCVSectionRequest {
  sectionType: SectionType;
  itemIds?: string[];
  included?: boolean;
  sortOrder?: number;
}

export interface ReorderCVSectionsRequest {
  sectionIds: string[];
}

export interface GeneratePDFResponse {
  cvId?: string;
  pdfUrl: string;
  publicUrl: string;
}

export interface ProfileHeader {
  fullName?: string;
  avatarUrl?: string;
  email?: string;
  phone?: string;
  address?: string;
  dob?: string;
  gender?: string;
  headline?: string;
  program?: string;
  classCode?: string;
  courseName?: string;
  linkedinUrl?: string;
  githubUrl?: string;
  portfolioUrl?: string;
}

// Preview types - reads live data from profile tables
export interface PersonalInfoPreview {
  fullName?: string;
  email?: string;
  phone?: string;
  address?: string;
  dob?: string;
  gender?: string;
  headline?: string;
}

export interface EducationPreview {
  id: string;
  school: string;
  major: string;
  fromDate?: string;
  toDate?: string;
  gpa?: string;
  note?: string;
}

export interface ProjectPreview {
  id: string;
  name: string;
  role?: string;
  description?: string;
  techStack?: string;
  repoUrl?: string;
  demoUrl?: string;
  startDate?: string;
  endDate?: string;
}

export interface CertificatePreview {
  id: string;
  name: string;
  issuer: string;
  issuedAt?: string;
  expiresAt?: string;
}

export interface BadgePreview {
  id: string;
  code?: string;
  name: string;
  icon?: string;
  description?: string;
  grantedAt?: string;
}

export interface SkillPreview {
  skillId: string;
  skillName: string;
  level: string;
  verifiedScore?: number;
  selfScore?: number;
  verificationStatus: string; // "Đã xác thực" or "Tự khai"
}

export interface InternshipTaskPreview {
  title?: string;
  acceptedScore?: string;
  acceptedAt?: string;
}

export interface InternshipPreview {
  id: string;
  batchName?: string;
  topicName?: string;
  groupName?: string;
  startDate?: string;
  endDate?: string;
  finalScore?: string;
  tasks: InternshipTaskPreview[];
}

export interface SummaryPreview {
  summary?: string;
}

export interface SectionPreviewData {
  sectionType: SectionType;
  included: boolean;
  sortOrder: number;
  data: PersonalInfoPreview | EducationPreview[] | ProjectPreview[] | CertificatePreview[] | SkillPreview[] | InternshipPreview[] | BadgePreview[] | SummaryPreview;
}

export interface CVPreviewResponse {
  id?: string;
  title: string;
  targetPosition?: string;
  template?: string;
  publicToken: string;
  isPublic: boolean;
  sections: SectionPreviewData[];
  header?: ProfileHeader;
}

// ===== HS-04 CV Endpoints =====

/**
 * Lấy danh sách CV của chính mình
 */
export const getMyCVs = (): Promise<ApiResponse<CV[]>> => {
  return api.get<CV[]>('/profiles/me/cvs', { silentError: true });
};

/**
 * Lấy chi tiết một CV
 */
export const getMyCV = (cvId: string): Promise<ApiResponse<CV>> => {
  return api.get<CV>(`/profiles/me/cvs/${cvId}`);
};

/**
 * Tạo CV mới
 */
export const createCV = (data: CreateCVRequest): Promise<ApiResponse<CV>> => {
  return api.post<CV>('/profiles/me/cvs', data);
};

/**
 * Cập nhật CV
 */
export const updateCV = (cvId: string, data: UpdateCVRequest): Promise<ApiResponse<CV>> => {
  return api.put<CV>(`/profiles/me/cvs/${cvId}`, data);
};

/**
 * Xóa CV
 */
export const deleteCV = (cvId: string): Promise<ApiResponse<null>> => {
  return api.delete<null>(`/profiles/me/cvs/${cvId}`);
};

/**
 * Cập nhật section của CV
 */
export const upsertCVSection = (cvId: string, data: UpdateCVSectionRequest): Promise<ApiResponse<CVSectionDto>> => {
  return api.put<CVSectionDto>(`/profiles/me/cvs/${cvId}/sections`, data);
};

/**
 * Xóa section của CV
 */
export const deleteCVSection = (cvId: string, sectionType: SectionType): Promise<ApiResponse<null>> => {
  return api.delete<null>(`/profiles/me/cvs/${cvId}/sections/${sectionType}`);
};

/**
 * Sắp xếp lại thứ tự sections
 */
export const reorderCVSections = (cvId: string, data: ReorderCVSectionsRequest): Promise<ApiResponse<null>> => {
  return api.put<null>(`/profiles/me/cvs/${cvId}/sections/order`, data);
};

/**
 * Xem trước CV (đọc dữ liệu live từ profile)
 */
export const getCVPreview = (cvId: string): Promise<ApiResponse<CVPreviewResponse>> => {
  return api.get<CVPreviewResponse>(`/profiles/me/cvs/${cvId}/preview`);
};

/**
 * Tạo PDF cho CV
 */
export const generateCVPDF = (cvId: string, baseUrl?: string): Promise<ApiResponse<GeneratePDFResponse>> => {
  return api.post<GeneratePDFResponse>(`/profiles/me/cvs/${cvId}/generate-pdf`, {}, {
    params: baseUrl ? { baseUrl } : undefined,
  });
};

/**
 * Lấy CV công khai (không cần auth)
 */
export const getPublicCV = (publicToken: string): Promise<ApiResponse<CV>> => {
  return api.get<CV>(`/profiles/public/${publicToken}`, { silentError: true });
};

/**
 * Lấy preview CV công khai (không cần auth)
 */
export const getPublicCVPreview = (publicToken: string): Promise<ApiResponse<CVPreviewResponse>> => {
  return api.get<CVPreviewResponse>(`/profiles/public/${publicToken}/preview`, { silentError: true });
};

/**
 * Tải hoặc xem PDF công khai
 */
export const downloadPublicPdf = (
  publicToken: string,
  options?: { inline?: boolean; baseUrl?: string }
): Promise<ApiResponse<Blob>> => {
  return api.get<Blob>(`/profiles/public/${publicToken}/pdf`, {
    params: {
      ...(options?.inline ? { inline: true } : {}),
      ...(options?.baseUrl ? { baseUrl: options.baseUrl } : {}),
    },
    responseType: 'blob',
    silentError: Boolean(options?.inline),
  });
};

/**
 * Tải PDF riêng tư (cần xác thực)
 */
export const downloadPrivatePdf = (
  cvId: string,
  options?: { inline?: boolean; baseUrl?: string }
): Promise<ApiResponse<Blob>> => {
  return api.get<Blob>(`/profiles/me/cvs/${cvId}/pdf`, {
    params: {
      ...(options?.inline ? { inline: true } : {}),
      ...(options?.baseUrl ? { baseUrl: options.baseUrl } : {}),
    },
    responseType: 'blob',
  });
};
