import { Suspense, lazy } from "react";
import { Routes, Route, Navigate } from "react-router-dom";
import { useAuthStore } from "../store/useAuthStore";
import { getRoleDefaultHomePath } from "../utils/roleRoutes";
import { MainLayout } from "../layouts/MainLayout";
import { AuthLayout } from "../layouts/AuthLayout";
import { ProtectedRoute } from "../components/auth/ProtectedRoute";
import { RoleGuard } from "../components/auth/RoleGuard";
import { RouteLoadingFallback } from "../components/feedback/RouteLoadingFallback";

// Pages
const LoginPage = lazy(() => import("../pages/auth/LoginPage").then(m => ({ default: m.LoginPage })));
const ResetPasswordPage = lazy(() => import("../pages/auth/ResetPasswordPage").then(m => ({ default: m.ResetPasswordPage })));
const UnauthorizedPage = lazy(() => import("../pages/common/UnauthorizedPage").then(m => ({ default: m.UnauthorizedPage })));
const NotFoundPage = lazy(() => import("../pages/common/NotFoundPage").then(m => ({ default: m.NotFoundPage })));
const NotificationsPage = lazy(() => import("../pages/common/NotificationsPage").then(m => ({ default: m.NotificationsPage })));
const InterviewRoomPage = lazy(() => import("../pages/common/InterviewRoomPage").then(m => ({ default: m.InterviewRoomPage })));

// HS-04 Public CV Page (no auth required)
const PublicCVPage = lazy(() => import("../pages/public/PublicCVPage").then(m => ({ default: m.PublicCVPage })));
const EvaluateTokenPage = lazy(() => import("../pages/public/EvaluateTokenPage").then(m => ({ default: m.EvaluateTokenPage })));
const InterviewConfirmationPage = lazy(() => import("../pages/public/InterviewConfirmationPage").then(m => ({ default: m.InterviewConfirmationPage })));
const isRumTestEnabled = import.meta.env.VITE_ENABLE_RUM_TEST === "true";
const RumTestPage = isRumTestEnabled
    ? lazy(() => import("../pages/common/RumTestPage").then(m => ({ default: m.RumTestPage })))
    : null;

// Feature Profile Pages
const EvaluationsPage = lazy(() => import("../features/profile/EvaluationsPage"));
const InternshipsPage = lazy(() => import("../features/profile/InternshipsPage"));

// DG-02: Self Assessment Pages
const SelfAssessmentPage = lazy(() => import("../features/profile/SelfAssessmentPage"));
const SkillComparisonPage = lazy(() => import("../features/profile/SkillComparisonPage"));

// DG-04: Mentor Evaluation Pages
const MentorTaskListPage = lazy(() => import("../features/profile/MentorTaskListPage"));
const MentorEvaluationFormPage = lazy(() => import("../features/profile/MentorEvaluationFormPage"));

// Role Dashboard Pages
const CandidateProfilePage = lazy(() => import("../pages/candidate/CandidateProfilePage").then(m => ({ default: m.CandidateProfilePage })));
const CandidateJobsPage = lazy(() => import("../pages/candidate/CandidateJobsPage").then(m => ({ default: m.default || m.CandidateJobsPage })));
const CandidateJobDetailPage = lazy(() => import("../pages/candidate/CandidateJobDetailPage").then(m => ({ default: m.default || m.CandidateJobDetailPage })));
const CandidateSavedJobsPage = lazy(() => import("../pages/candidate/CandidateSavedJobsPage").then(m => ({ default: m.default || m.CandidateSavedJobsPage })));
const CandidateLearningPage = lazy(() => import("../pages/candidate/CandidateLearningPage"));
const CandidateInterviewsPage = lazy(() => import("../pages/candidate/CandidateInterviewsPage").then(m => ({ default: m.CandidateInterviewsPage })));
const CandidateOffersPage = lazy(() => import("../pages/candidate/CandidateOffersPage").then(m => ({ default: m.CandidateOffersPage })));
const CandidateRecruitmentsPage = lazy(() => import("../pages/candidate/CandidateRecruitmentsPage").then(m => ({ default: m.CandidateRecruitmentsPage })));
const CandidateCVPage = lazy(() => import("../pages/candidate/CandidateCVPage").then(m => ({ default: m.CandidateCVPage })));
const CareerLayout = lazy(() => import("../features/career/CareerLayout").then(m => ({ default: m.CareerLayout })));
const OverviewPage = lazy(() => import("../pages/career/OverviewPage").then(m => ({ default: m.OverviewPage })));
const RecommendationsPage = lazy(() => import("../pages/career/RecommendationsPage").then(m => ({ default: m.RecommendationsPage })));
const SkillsPage = lazy(() => import("../pages/career/SkillsPage").then(m => ({ default: m.SkillsPage })));
const CareerAssistantPage = lazy(() => import("../pages/career/CareerAssistantPage").then(m => ({ default: m.CareerAssistantPage })));
const HrCompanyPage = lazy(() => import("../pages/hr/HrCompanyPage").then(m => ({ default: m.HrCompanyPage })));
const HrJobsPage = lazy(() => import("../pages/hr/HrJobsPage").then(m => ({ default: m.HrJobsPage })));
const HrJobFormPage = lazy(() => import("../pages/hr/HrJobFormPage").then(m => ({ default: m.HrJobFormPage })));
const HrInterviewSchedulePage = lazy(() => import("../pages/hr/HrInterviewSchedulePage").then(m => ({ default: m.HrInterviewSchedulePage })));
const HrSentInvitationsPage = lazy(() => import("../pages/hr/HrSentInvitationsPage").then(m => ({ default: m.HrSentInvitationsPage })));
const HrInterviewHistoryPage = lazy(() => import("../pages/hr/HrInterviewHistoryPage").then(m => ({ default: m.HrInterviewHistoryPage })));
const HrApplicationsPage = lazy(() => import("../pages/hr/HrApplicationsPage").then(m => ({ default: m.HrApplicationsPage })));
const HrCandidatesPage = lazy(() => import("../pages/hr/HrCandidatesPage").then(m => ({ default: m.default || m.HrCandidatesPage })));
const HrCandidateDetailPage = lazy(() => import("../pages/hr/HrCandidateDetailPage").then(m => ({ default: m.HrCandidateDetailPage })));
const HrIocPage = lazy(() => import("../pages/hr/HrIocPage"));
const InterviewPracticeListPage = lazy(() => import("../pages/candidate/InterviewPracticeListPage").then(m => ({ default: m.InterviewPracticeListPage })));
const InterviewPracticePage = lazy(() => import("../pages/candidate/InterviewPracticePage").then(m => ({ default: m.InterviewPracticePage })));
const MentorStudentsPage = lazy(() => import("../pages/mentor/MentorStudentsPage").then(m => ({ default: m.MentorStudentsPage })));
const MentorReportsPage = lazy(() => import("../pages/mentor/MentorReportsPage").then(m => ({ default: m.MentorReportsPage })));
const MentorInternalProposalsPage = lazy(() => import("../pages/mentor/MentorInternalProposalsPage").then(m => ({ default: m.MentorInternalProposalsPage })));
const HrInternalProposalsPage = lazy(() => import("../pages/hr/HrInternalProposalsPage").then(m => ({ default: m.HrInternalProposalsPage })));
const StaffInternalProposalsPage = lazy(() => import("../pages/staff/StaffInternalProposalsPage").then(m => ({ default: m.StaffInternalProposalsPage })));
const StaffProposePrivateJdPage = lazy(() => import("../pages/staff/StaffProposePrivateJdPage").then(m => ({ default: m.StaffProposePrivateJdPage })));
const InternalDiscussionsPage = lazy(() => import("../pages/common/InternalDiscussionsPage").then(m => ({ default: m.InternalDiscussionsPage })));
const HrInternComplaintsPage = lazy(() => import("../pages/hr/HrInternComplaintsPage").then(m => ({ default: m.HrInternComplaintsPage })));
const StaffInternComplaintsPage = lazy(() => import("../pages/staff/StaffInternComplaintsPage").then(m => ({ default: m.StaffInternComplaintsPage })));
const MentorInternComplaintsPage = lazy(() => import("../pages/mentor/MentorInternComplaintsPage").then(m => ({ default: m.MentorInternComplaintsPage })));
const StaffJobsPage = lazy(() => import("../pages/staff/StaffJobsPage").then(m => ({ default: m.StaffJobsPage })));
const StaffCompaniesPage = lazy(() => import("../pages/staff/StaffCompaniesPage").then(m => ({ default: m.StaffCompaniesPage })));
const StaffCompanyDetailPage = lazy(() => import("../pages/staff/StaffCompanyDetailPage").then(m => ({ default: m.StaffCompanyDetailPage })));
const StaffCandidatesPage = lazy(() => import("../pages/staff/StaffCandidatesPage").then(m => ({ default: m.StaffCandidatesPage })));
const StaffCandidateDetailPage = lazy(() => import("../pages/staff/StaffCandidateDetailPage").then(m => ({ default: m.StaffCandidateDetailPage })));
const StaffRecruitmentsPage = lazy(() => import("../pages/staff/StaffRecruitmentsPage").then(m => ({ default: m.StaffRecruitmentsPage })));
const RecruitmentDetailPage = lazy(() => import("../pages/hr/RecruitmentDetailPage").then(m => ({ default: m.RecruitmentDetailPage })));
const StaffContactRequestsPage = lazy(() => import("../pages/staff/StaffContactRequestsPage").then(m => ({ default: m.StaffContactRequestsPage })));
const StaffContactAccessLogsPage = lazy(() => import("../pages/staff/StaffContactAccessLogsPage").then(m => ({ default: m.StaffContactAccessLogsPage })));

// NT-05: Đồng bộ dữ liệu LMS, Khảo thí, LMS-PM
const StaffSyncPage = lazy(() => import("../pages/staff/StaffSyncPage").then(m => ({ default: m.default || m.StaffSyncPage })));
const StaffEvaluationTemplatesPage = lazy(() => import("../pages/staff/StaffEvaluationTemplatesPage").then(m => ({ default: m.StaffEvaluationTemplatesPage })));

// Admin Pages
// AD-02: Admin Announcements
const AdminAnnouncementsPage = lazy(() => import("../pages/admin/AdminAnnouncementsPage").then(m => ({ default: m.AdminAnnouncementsPage })));

// AD-03: Admin Email Templates
const AdminEmailTemplatesPage = lazy(() => import("../pages/admin/AdminEmailTemplatesPage").then(m => ({ default: m.AdminEmailTemplatesPage })));

// DG-03: Admin Badge Management
const AdminBadgesPage = lazy(() => import("../pages/admin/AdminBadgesPage"));

// AI-05: Admin AI Governance
const AdminAiConfigPage = lazy(() => import("../pages/admin/AdminAiConfigPage"));
const AdminAiLogsPage = lazy(() => import("../pages/admin/AdminAiLogsPage"));
const AdminUsersPage = lazy(() => import("../pages/admin/AdminUsersPage").then(m => ({ default: m.AdminUsersPage })));
const AdminSettingsPage = lazy(() => import("../pages/admin/AdminSettingsPage").then(m => ({ default: m.AdminSettingsPage })));
const AdminAuditLogsPage = lazy(() => import("../pages/admin/AdminAuditLogsPage").then(m => ({ default: m.AdminAuditLogsPage })));
const AdminOverridesPage = lazy(() => import("../pages/admin/AdminOverridesPage").then(m => ({ default: m.AdminOverridesPage })));
const AdminMonitoringPage = lazy(() => import("../pages/admin/AdminMonitoringPage").then(m => ({ default: m.AdminMonitoringPage })));
const AdminDashboardPage = lazy(() => import("../pages/admin/AdminDashboardPage").then(m => ({ default: m.AdminDashboardPage })));

// NT-12: Admin Management
const AdminManagementPage = lazy(() => import("../pages/admin/AdminManagementPage").then(m => ({ default: m.AdminManagementPage })));

// TT-02: BỔ SUNG IMPORT 2 TRANG MỚI
const HrInternsPage = lazy(() => import("../pages/hr/HrInternsPage"));
const HrInternDetailPage = lazy(() => import("../pages/hr/HrInternDetailPage"));
const StaffPlacementPage = lazy(() => import("../pages/staff/StaffPlacementPage"));
const StaffUpskillingPage = lazy(() => import("../pages/staff/StaffUpskillingPage").then(m => ({ default: m.StaffUpskillingPage })));
const HrJobDetailPage = lazy(() => import("../pages/hr/HrJobDetailPage").then(m => ({ default: m.HrJobDetailPage })));
const StaffJobDetailPage = lazy(() => import("../pages/staff/StaffJobDetailPage").then(m => ({ default: m.StaffJobDetailPage })));

// DN-03: HR và candidate pages
const HrJobCandidatesPage = lazy(() => import("../pages/hr/HrJobCandidatesPage").then(m => ({ default: m.HrJobCandidatesPage })));
const CandidateInvitationsPage = lazy(() => import("../pages/candidate/CandidateInvitationsPage").then(m => ({ default: m.CandidateInvitationsPage })));
const CandidateContactRequestsPage = lazy(() => import("../pages/candidate/CandidateContactRequestsPage").then(m => ({ default: m.CandidateContactRequestsPage })));

// UT-04: Recruitment Kanban Board
const RecruitmentBoardPage = lazy(() => import("../pages/recruitment/RecruitmentBoardPage").then(m => ({ default: m.RecruitmentBoardPage })));

// UT-05: BÁO CÁO TUYỂN DỤNG
const RecruitmentReportPage = lazy(() => import("../pages/hr/RecruitmentReportPage"));

function RootRedirect() {
    const { user, isAuthenticated } = useAuthStore();

    if (!isAuthenticated || !user) {
        return <Navigate to="/login" replace />;
    }

    return <Navigate to={getRoleDefaultHomePath(user.role)} replace />;
}

export function AppRoutes() {
    return (
        <Suspense fallback={<RouteLoadingFallback />}>
            <Routes>
                {/* Authentication */}
                <Route element={<AuthLayout />}>
                    <Route path="/login" element={<LoginPage />} />
                    <Route
                        path="/reset-password"
                        element={<ResetPasswordPage />}
                    />
                </Route>

                <Route
                    path="/unauthorized"
                    element={<UnauthorizedPage />}
                />

                {/* Public CV Page - no auth required (HS-04) */}
                <Route path="/p/:publicToken" element={<PublicCVPage />} />
                <Route path="/evaluate/:token" element={<EvaluateTokenPage />} />
                <Route path="/interviews/confirm" element={<InterviewConfirmationPage />} />
                {RumTestPage && (
                    <Route path="/__rum-test" element={<RumTestPage />} />
                )}

                <Route element={<ProtectedRoute />}>
                    <Route element={<RoleGuard allowedRoles={["CANDIDATE", "HR"]} />}>
                        <Route path="/interviews/room/:scheduleId" element={<InterviewRoomPage />} />
                    </Route>
                    <Route element={<MainLayout />}>
                        <Route path="/" element={<RootRedirect />} />
                        <Route path="/profile" element={<RootRedirect />} />
                        <Route path="/notifications" element={<NotificationsPage />} />

                        {/* =========================
                        CANDIDATE
                    ========================= */}
                        <Route
                            element={
                                <RoleGuard allowedRoles={["CANDIDATE"]} />
                            }
                        >
                            <Route
                                path="/candidate/profile"
                                element={<CandidateProfilePage />}
                            />

                            <Route
                                path="/candidate/jobs"
                                element={<CandidateJobsPage />}
                            />

                            <Route
                                path="/candidate/jobs/:id"
                                element={<CandidateJobDetailPage />}
                            />

                            <Route
                                path="/candidate/jobs/saved"
                                element={<CandidateSavedJobsPage />}
                            />

                            <Route
                                path="/candidate/interview-practice"
                                element={<Navigate to="/candidate/career/interviews" replace />}
                            />

                            <Route
                                path="/candidate/interview-practice/:id"
                                element={<InterviewPracticePage />}
                            />

                            <Route
                                path="/candidate/career/interviews/:id"
                                element={<InterviewPracticePage />}
                            />

                            <Route
                                path="/candidate/interview-practices"
                                element={<Navigate to="/candidate/career/interviews" replace />}
                            />

                            <Route
                                path="/candidate/career"
                                element={<CareerLayout />}
                            >
                                <Route index element={<OverviewPage />} />
                                <Route path="recommendations" element={<RecommendationsPage />} />
                                <Route path="skills" element={<SkillsPage />} />
                                <Route path="interviews" element={<InterviewPracticeListPage />} />
                                <Route path="assistant" element={<CareerAssistantPage />} />
                            </Route>

                            <Route
                                path="/candidate/recruitments"
                                element={<CandidateRecruitmentsPage />}
                            />

                            <Route
                                path="/candidate/applications"
                                element={<CandidateRecruitmentsPage />}
                            />

                            <Route
                                path="/candidate/interviews"
                                element={<CandidateInterviewsPage />}
                            />

                            <Route
                                path="/candidate/offers"
                                element={<CandidateOffersPage />}
                            />

                            <Route
                                path="/candidate/learning"
                                element={<CandidateLearningPage />}
                            />

                            <Route
                                path="/candidate/cv"
                                element={<CandidateCVPage />}
                            />

                            <Route
                                path="/candidate/evaluations"
                                element={<EvaluationsPage />}
                            />

                            <Route
                                path="/profile/evaluations"
                                element={<EvaluationsPage />}
                            />

                            <Route
                                path="/profile/skills"
                                element={<Navigate to="/candidate/profile" replace />}
                            />

                            <Route
                                path="/profile/internships"
                                element={<InternshipsPage />}
                            />

                            <Route
                                path="/profile/self-assessment"
                                element={<SelfAssessmentPage />}
                            />

                            <Route
                                path="/profile/skill-comparison"
                                element={<SkillComparisonPage />}
                            />

                            <Route
                                path="/candidate/invitations"
                                element={<CandidateInvitationsPage />}
                            />

                            <Route
                                path="/candidate/contact-requests"
                                element={<CandidateContactRequestsPage />}
                            />
                        </Route>

                        {/* =========================
                        HR
                    ========================= */}
                        <Route
                            element={<RoleGuard allowedRoles={["HR"]} />}
                        >
                            <Route
                                path="/hr/company"
                                element={<HrCompanyPage />}
                            />

                            <Route
                                path="/hr/jobs"
                                element={<HrJobsPage />}
                            />

                            <Route
                                path="/hr/jobs/new"
                                element={<HrJobFormPage />}
                            />

                            <Route
                                path="/hr/jobs/:id/edit"
                                element={<HrJobFormPage />}
                            />

                            <Route
                                path="/hr/jobs/:id"
                                element={<HrJobDetailPage />}
                            />

                            <Route
                                path="/hr/applications"
                                element={<HrApplicationsPage />}
                            />

                            <Route
                                path="/hr/candidates"
                                element={<HrCandidatesPage />}
                            />

                            <Route
                                path="/hr/candidates/:userId"
                                element={<HrCandidateDetailPage />}
                            />

                            <Route
                                path="/hr/interviews"
                                element={<HrInterviewSchedulePage />}
                            />

                            <Route
                                path="/hr/interview-invitations"
                                element={<HrSentInvitationsPage />}
                            />

                            <Route
                                path="/hr/interview-history"
                                element={<HrInterviewHistoryPage />}
                            />

                            <Route
                                path="/hr/applications/:id"
                                element={<RecruitmentDetailPage />}
                            />

                            <Route
                                path="/hr/recruitments/:id"
                                element={<RecruitmentDetailPage />}
                            />

                            {/* TT-02: BỔ SUNG ROUTE THỰC TẬP SINH CỦA HR */}
                            <Route
                                path="/hr/ioc"
                                element={<HrIocPage />}
                            />
                            <Route
                                path="/hr/interns"
                                element={<HrInternsPage />}
                            />
                            <Route
                                path="/hr/interns/:userId"
                                element={<HrInternDetailPage />}
                            />
                            <Route
                                path="/hr/internal-proposals"
                                element={<HrInternalProposalsPage />}
                            />
                            <Route
                                path="/hr/internal-discussions"
                                element={<InternalDiscussionsPage />}
                            />
                            <Route
                                path="/hr/intern-complaints"
                                element={<HrInternComplaintsPage />}
                            />

                            {/* UT-05: BÁO CÁO TUYỂN DỤNG CỦA HR */}
                            <Route
                                path="/hr/reports"
                                element={<RecruitmentReportPage />}
                            />

                            <Route
                                path="/hr/jobs/overview"
                                element={<Navigate to="/hr/jobs" replace />}
                            />

                            <Route
                                path="/hr/jobs/:id/candidates"
                                element={<HrJobCandidatesPage />}
                            />

                            {/* UT-04: Recruitment Kanban Board */}
                            <Route
                                path="/hr/jobs/:id/board"
                                element={<RecruitmentBoardPage />}
                            />
                        </Route>

                        {/* =========================
                        MENTOR
                    ========================= */}
                        <Route
                            element={
                                <RoleGuard allowedRoles={["MENTOR"]} />
                            }
                        >
                            <Route
                                path="/mentor/students"
                                element={<MentorStudentsPage />}
                            />

                            <Route
                                path="/mentor/internal-proposals"
                                element={<MentorInternalProposalsPage />}
                            />
                            <Route
                                path="/mentor/internal-discussions"
                                element={<InternalDiscussionsPage />}
                            />

                            <Route
                                path="/mentor/intern-complaints"
                                element={<MentorInternComplaintsPage />}
                            />

                            <Route
                                path="/mentor/evaluations"
                                element={<MentorTaskListPage />}
                            />

                            <Route
                                path="/mentor/evaluations/:id"
                                element={<MentorEvaluationFormPage />}
                            />

                            <Route
                                path="/mentor/reports"
                                element={<MentorReportsPage />}
                            />
                        </Route>

                        {/* =========================
                        STAFF & ADMIN
                    ========================= */}
                        <Route
                            element={
                                <RoleGuard
                                    allowedRoles={["STAFF", "ADMIN"]}
                                />
                            }
                        >
                            <Route
                                path="/staff/jobs"
                                element={<StaffJobsPage />}
                            />

                            <Route
                                path="/staff/jobs/:id"
                                element={<StaffJobDetailPage />}
                            />

                            {/* UT-04: Recruitment Kanban Board (read-only for STAFF) */}
                            <Route
                                path="/staff/jobs/:id/board"
                                element={<RecruitmentBoardPage />}
                            />

                            <Route
                                path="/staff/companies"
                                element={<StaffCompaniesPage />}
                            />

                            <Route
                                path="/staff/companies/:id"
                                element={<StaffCompanyDetailPage />}
                            />

                            <Route
                                path="/staff/recruitments"
                                element={<StaffRecruitmentsPage />}
                            />

                            <Route
                                path="/staff/recruitments/:id"
                                element={<RecruitmentDetailPage />}
                            />

                            <Route
                                path="/staff/upskilling"
                                element={<StaffUpskillingPage />}
                            />

                            <Route
                                path="/staff/ioc"
                                element={<Navigate to="/staff/placements" replace />}
                            />

                            <Route
                                path="/staff/unlock-contacts"
                                element={<Navigate to="/staff/contact-requests" replace />}
                            />

                            <Route
                                path="/staff/candidates"
                                element={<StaffCandidatesPage />}
                            />

                            <Route
                                path="/staff/candidates/:userId"
                                element={<StaffCandidateDetailPage />}
                            />

                            {/* TT-02: BỔ SUNG ROUTE GHÉP THỰC TẬP CHO STAFF */}
                            <Route
                                path="/staff/placements"
                                element={<StaffPlacementPage />}
                            />

                            <Route
                                path="/staff/internal-proposals"
                                element={<StaffInternalProposalsPage />}
                            />

                            <Route
                                path="/staff/internal-proposals/new"
                                element={<StaffProposePrivateJdPage />}
                            />
                            <Route
                                path="/staff/internal-proposals/:id/edit"
                                element={<StaffProposePrivateJdPage />}
                            />
                            <Route
                                path="/staff/internal-discussions"
                                element={<InternalDiscussionsPage />}
                            />

                            <Route
                                path="/staff/intern-complaints"
                                element={<StaffInternComplaintsPage />}
                            />

                            {/* UT-03: Contact Access Control */}
                            <Route
                                path="/staff/contact-requests"
                                element={<StaffContactRequestsPage />}
                            />

                            <Route
                                path="/staff/contact-access-logs"
                                element={<StaffContactAccessLogsPage />}
                            />

                            {/* NT-05: Đồng bộ dữ liệu LMS, Khảo thí, LMS-PM */}
                            <Route
                                path="/staff/sync"
                                element={<StaffSyncPage />}
                            />

                            {/* Quản lý mẫu khung đánh giá năng lực (mở rộng quyền vận hành cho Staff) */}
                            <Route
                                path="/staff/evaluation-templates"
                                element={<StaffEvaluationTemplatesPage />}
                            />

                            {/* UT-05: BÁO CÁO TUYỂN DỤNG CỦA STAFF */}
                            <Route
                                path="/staff/reports"
                                element={<RecruitmentReportPage />}
                            />
                        </Route>

                        {/* =========================
                        ADMIN
                    ========================= */}
                        <Route
                            element={
                                <RoleGuard allowedRoles={["ADMIN"]} />
                            }
                        >
                            {/* AD-01: Dashboard tổng quan quản trị */}
                            <Route
                                path="/admin/dashboard"
                                element={<AdminDashboardPage />}
                            />

                            {/* AD-02: Thông báo toàn hệ thống */}
                            <Route
                                path="/admin/announcements"
                                element={<AdminAnnouncementsPage />}
                            />

                            {/* AD-03: Template Email */}
                            <Route
                                path="/admin/email-templates"
                                element={<AdminEmailTemplatesPage />}
                            />

                            {/* DG-01: Chuyển hướng về trang Quản trị Kỹ năng & Mẫu phiếu hợp nhất */}
                            <Route
                                path="/admin/skills"
                                element={<Navigate to="/admin/management" replace />}
                            />

                            {/* DG-03: Quản lý huy hiệu Candidate */}
                            <Route
                                path="/admin/badges"
                                element={<AdminBadgesPage />}
                            />

                            {/* AI-05: Quản trị AI */}
                            <Route
                                path="/admin/ai-config"
                                element={<AdminAiConfigPage />}
                            />
                            <Route
                                path="/admin/ai-logs"
                                element={<AdminAiLogsPage />}
                            />
                            <Route
                                path="/admin/users"
                                element={<AdminUsersPage />}
                            />
                            <Route
                                path="/admin/settings"
                                element={<AdminSettingsPage />}
                            />

                            {/* NT-12: Quản trị hệ thống - Kỹ năng, Trọng số, Mẫu phiếu, Báo sai, Nhật ký */}
                            <Route
                                path="/admin/management"
                                element={<AdminManagementPage />}
                            />

                            {/* NT-12: Hàng chờ báo sai bằng chứng */}
                            <Route
                                path="/admin/overrides"
                                element={<AdminOverridesPage />}
                            />

                            <Route
                                path="/admin/audit-logs"
                                element={<AdminAuditLogsPage />}
                            />

                            <Route
                                path="/admin/monitoring"
                                element={<AdminMonitoringPage />}
                            />
                        </Route>
                    </Route>
                </Route>

                {/* 404 */}
                <Route
                    path="*"
                    element={<NotFoundPage />}
                />
            </Routes>
        </Suspense>
    );
}