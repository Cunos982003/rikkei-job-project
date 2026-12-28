import { useState, useRef, useEffect, useCallback, useMemo } from "react";
import { createPortal } from "react-dom";
import { Link, useNavigate, useLocation } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Briefcase,
  GraduationCap,
  Sparkles,
  CalendarCheck,
  Award,
  Gift,
  Heart,
  LogOut,
  ChevronDown,
  User as UserIcon,
  KeyRound,
  Menu,
  X,
  Search,
  CheckCircle2,
  FileText,
  ClipboardCheck,
  Building2,
  CheckSquare,
  Layers,
  UserCheck,
  RefreshCw,
  Sliders,
  AlertOctagon,
  ShieldCheck,
  FileEdit,
  Users,
  Mail,
  MessageSquare,
  Send,
  History,
  BarChart3,
  Activity,
  LayoutDashboard,
  Settings,
  Bot,
} from "lucide-react";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import { candidateKeys } from "../../api/queryKeys";
import { candidateJobsApi } from "../../api/endpoints/candidateJobs.api";
import { jobsApi } from "../../api/endpoints/jobs.api";
import { ChangePasswordModal } from "../auth/ChangePasswordModal";
import { NotificationBell } from "../notification/NotificationBell";
import { cn } from "../../utils/cn";
import { ROLE_DEFAULT_HOME_PATHS } from "../../utils/roleRoutes";
import type { Role } from "../../api/endpoints/auth.api";

export interface NavGroupItem {
  title: string;
  description: string;
  path: string;
  icon: React.ComponentType<{ className?: string }>;
  badge?: string;
}

export interface NavGroup {
  id: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  items: NavGroupItem[];
}

interface RoleConfig {
  brandTitle: string;
  brandSubtitle: string;
  homePath: string;
  roleDisplayName: string;
  roleBadgeText: string;
  drawerTitle: string;
  profileAction: {
    label: string;
    path: string;
    icon: React.ComponentType<{ className?: string }>;
  };
  quickAction?: {
    label: string;
    path: string;
    icon: React.ComponentType<{ className?: string }>;
  };
  groups: NavGroup[];
}

const ROLE_NAV_CONFIGS: Record<Role, RoleConfig> = {
  CANDIDATE: {
    brandTitle: "Rikkei Jobs",
    brandSubtitle: "Cổng Việc Làm & Năng Lực IT",
    homePath: ROLE_DEFAULT_HOME_PATHS.CANDIDATE,
    roleDisplayName: "Ứng viên",
    roleBadgeText: "Tài khoản LMS đã xác thực",
    drawerTitle: "Menu Ứng Viên",
    profileAction: {
      label: "Hồ sơ năng lực LMS",
      path: "/candidate/profile",
      icon: UserIcon,
    },
    groups: [
      {
        id: "jobs",
        label: "Việc làm",
        icon: Briefcase,
        items: [
          {
            title: "Tìm việc làm",
            description: "Khám phá hàng trăm cơ hội việc làm IT mới nhất",
            path: "/candidate/jobs",
            icon: Search,
          },
          {
            title: "Việc làm phù hợp (AI Match)",
            description: "Gợi ý việc làm sát nhất với năng lực của bạn",
            path: "/candidate/career",
            icon: Sparkles,
            badge: "AI",
          },
          {
            title: "Việc làm đã ứng tuyển",
            description: "Theo dõi tiến độ hồ sơ và kết quả tuyển dụng",
            path: "/candidate/recruitments",
            icon: FileText,
          },
          {
            title: "Việc làm đã lưu",
            description: "Danh sách công việc bạn đã thả tim theo dõi",
            path: "/candidate/jobs/saved",
            icon: Heart,
          },
        ],
      },
      {
        id: "learning",
        label: "Năng lực & Học tập",
        icon: GraduationCap,
        items: [
          {
            title: "Tự đánh giá năng lực",
            description: "Đo lường kỹ năng và đối chiếu với tiêu chuẩn nghề",
            path: "/profile/self-assessment",
            icon: ClipboardCheck,
          },
          {
            title: "Cổng học bổ sung LMS",
            description: "Khóa học ngắn hạn bổ sung khoảng thiếu hụt kỹ năng",
            path: "/candidate/learning",
            icon: GraduationCap,
            badge: "LMS",
          },
          {
            title: "Kết quả đánh giá / Khảo thí",
            description: "Xem điểm thi, đánh giá chuyên môn và kết quả khảo thí",
            path: "/candidate/evaluations",
            icon: Award,
          },
          {
            title: "Trợ lý AI (Rikkei Buddy)",
            description: "Chatbot tư vấn lộ trình học tập và phát triển nghề nghiệp",
            path: "/candidate/career/assistant",
            icon: Bot,
            badge: "AI",
          },
        ],
      },
      {
        id: "interview",
        label: "Phỏng vấn",
        icon: CalendarCheck,
        items: [
          {
            title: "Luyện phỏng vấn AI",
            description: "Mô phỏng phỏng vấn thực tế với trợ lý ảo AI",
            path: "/candidate/interview-practice",
            icon: Sparkles,
            badge: "HOT",
          },
          {
            title: "Lịch phỏng vấn doanh nghiệp",
            description: "Quản lý ca phỏng vấn và xác nhận thời gian",
            path: "/candidate/interviews",
            icon: CalendarCheck,
          },
        ],
      },
      {
        id: "profile_offers",
        label: "Hồ sơ & Đãi ngộ",
        icon: Award,
        items: [
          {
            title: "Hồ sơ kỹ năng LMS",
            description: "Hồ sơ năng lực cá nhân đã đồng bộ từ học viện LMS",
            path: "/candidate/profile",
            icon: UserIcon,
          },
          {
            title: "CV của tôi",
            description: "Tạo và quản lý CV, xuất PDF với mã QR công khai",
            path: "/candidate/cv",
            icon: FileText,
          },
          {
            title: "Thư mời nhận việc (Offers)",
            description: "Xem xét đãi ngộ và phản hồi thư mời làm việc",
            path: "/candidate/offers",
            icon: Gift,
          },
          {
            title: "Lời mời ứng tuyển",
            description: "Xem lời mời ứng tuyển và phản hồi đối với từng vị trí",
            path: "/candidate/invitations",
            icon: Mail,
          },
          {
            title: "Yêu cầu mở liên hệ",
            description: "Phê duyệt hoặc từ chối doanh nghiệp đề nghị xem Email & SĐT",
            path: "/candidate/contact-requests",
            icon: KeyRound,
          },
          {
            title: "Lịch sử thực tập IOC",
            description: "Theo dõi quá trình thực tập và nghiệm thu dự án IOC",
            path: "/profile/internships",
            icon: Layers,
          },
        ],
      },
    ],
  },

  HR: {
    brandTitle: "Rikkei Jobs",
    brandSubtitle: "Cổng Nhà Tuyển Dụng",
    homePath: ROLE_DEFAULT_HOME_PATHS.HR,
    roleDisplayName: "Nhà Tuyển Dụng",
    roleBadgeText: "Doanh nghiệp đối tác Rikkei",
    drawerTitle: "Menu Nhà Tuyển Dụng",
    profileAction: {
      label: "Hồ sơ công ty",
      path: "/hr/company",
      icon: Building2,
    },
    quickAction: {
      label: "Đăng tin mới",
      path: "/hr/jobs/new",
      icon: FileEdit,
    },
    groups: [
      {
        id: "company_recruitment",
        label: "Công ty & Tin tuyển dụng",
        icon: Building2,
        items: [
          {
            title: "Hồ sơ công ty",
            description: "Cập nhật thông tin cơ bản & thương hiệu doanh nghiệp",
            path: "/hr/company",
            icon: Building2,
          },
          {
            title: "Tin tuyển dụng",
            description: "Quản lý và theo dõi các tin đăng tuyển dụng hiện có",
            path: "/hr/jobs",
            icon: Briefcase,
          },
          {
            title: "Đăng tin mới",
            description: "Tạo tin tuyển dụng mới để tiếp cận nhân tài IT",
            path: "/hr/jobs/new",
            icon: FileEdit,
            badge: "Mới",
          },
        ],
      },
      {
        id: "candidates_applications",
        label: "Ứng viên & Báo cáo",
        icon: Users,
        items: [
          {
            title: "Đơn ứng tuyển",
            description: "Tiếp nhận và sàng lọc hồ sơ ứng viên nộp vào",
            path: "/hr/applications",
            icon: FileText,
          },
          {
            title: "Tìm kiếm ứng viên",
            description: "Tra cứu hồ sơ nhân tài IT và đánh giá năng lực",
            path: "/hr/candidates",
            icon: Search,
            badge: "AI Match",
          },
          {
            title: "Báo cáo & Thống kê tuyển dụng",
            description: "Phân tích phễu tuyển dụng, hiệu suất phỏng vấn và offer",
            path: "/hr/reports",
            icon: BarChart3,
          },
        ],
      },
      {
        id: "interviews_offers",
        label: "Phỏng vấn & Đãi ngộ",
        icon: CalendarCheck,
        items: [
          {
            title: "Lịch phỏng vấn & Offer",
            description: "Sắp xếp ca phỏng vấn và gửi thư mời làm việc",
            path: "/hr/interviews",
            icon: CalendarCheck,
          },
          {
            title: "Lịch phỏng vấn đã gửi",
            description: "Theo dõi lời mời & khung giờ đã gửi tới ứng viên",
            path: "/hr/interview-invitations",
            icon: Send,
          },
          {
            title: "Lịch sử phỏng vấn",
            description: "Xem lại kết quả đánh giá và video buổi phỏng vấn",
            path: "/hr/interview-history",
            icon: History,
          },
        ],
      },
      {
        id: "ioc_internships",
        label: "Thực tập IOC",
        icon: Layers,
        items: [
          {
            title: "Đợt thực tập IOC",
            description: "Đăng ký tiếp nhận sinh viên theo các đợt thực tập Rikkei",
            path: "/hr/ioc",
            icon: Layers,
          },
          {
            title: "Thực tập sinh của tôi",
            description: "Theo dõi tiến độ và đánh giá thực tập sinh tại công ty",
            path: "/hr/interns",
            icon: UserCheck,
          },
          {
            title: "Đề xuất thực tập nội bộ",
            description: "Tiếp nhận đề xuất từ Mentor & Cán bộ vận hành (Staff), trao đổi và kích hoạt JD Private gắn IOC",
            path: "/hr/internal-proposals",
            icon: FileEdit,
            badge: "Private JD",
          },
          {
            title: "Trao đổi JD Nội bộ",
            description: "Kênh nhắn tin realtime (Zalo) theo từng JD đang trao đổi với Staff & Mentor",
            path: "/hr/internal-discussions",
            icon: MessageSquare,
            badge: "Realtime",
          },
          {
            title: "Khiếu nại học viên IOC",
            description: "Gửi báo cáo vi phạm học viên qua Staff & Mentor và theo dõi kết quả xử lý",
            path: "/hr/intern-complaints",
            icon: AlertOctagon,
          },
        ],
      },
    ],
  },

  STAFF: {
    brandTitle: "Rikkei Jobs",
    brandSubtitle: "Cổng Cán Bộ Vận Hành",
    homePath: ROLE_DEFAULT_HOME_PATHS.STAFF,
    roleDisplayName: "Cán Bộ Vận Hành",
    roleBadgeText: "Ban Tuyển Sinh & Đào Tạo",
    drawerTitle: "Menu Cán Bộ Vận Hành",
    profileAction: {
      label: "Quản lý doanh nghiệp",
      path: "/staff/companies",
      icon: Building2,
    },
    quickAction: {
      label: "Đồng bộ LMS",
      path: "/staff/sync",
      icon: RefreshCw,
    },
    groups: [
      {
        id: "operations_review",
        label: "Kiểm duyệt & Tuyển dụng",
        icon: ClipboardCheck,
        items: [
          {
            title: "Duyệt hồ sơ ứng viên",
            description: "Kiểm duyệt hồ sơ năng lực và thông tin ứng viên",
            path: "/staff/candidates",
            icon: ClipboardCheck,
          },
          {
            title: "Duyệt tin tuyển dụng",
            description: "Phê duyệt các tin tuyển dụng từ doanh nghiệp",
            path: "/staff/jobs",
            icon: CheckSquare,
          },
          {
            title: "Quản lý đơn tuyển dụng",
            description: "Theo dõi toàn bộ đơn ứng tuyển trên hệ thống",
            path: "/staff/recruitments",
            icon: FileText,
          },
          {
            title: "Báo cáo tổng hợp tuyển dụng",
            description: "Thống kê tổng hợp hoạt động tuyển dụng toàn hệ thống",
            path: "/staff/reports",
            icon: BarChart3,
          },
        ],
      },
      {
        id: "companies_security",
        label: "Doanh nghiệp & Bảo mật",
        icon: Building2,
        items: [
          {
            title: "Doanh nghiệp & HR",
            description: "Quản lý đối tác doanh nghiệp và tài khoản HR",
            path: "/staff/companies",
            icon: Building2,
          },
          {
            title: "Yêu cầu mở khóa liên hệ",
            description: "Tra cứu lịch sử yêu cầu mở liên hệ giữa HR và Ứng viên",
            path: "/staff/contact-requests",
            icon: KeyRound,
            badge: "Giám sát",
          },
          {
            title: "Nhật ký truy cập liên hệ",
            description: "Tra cứu lịch sử truy cập thông tin liên hệ nhạy cảm",
            path: "/staff/contact-access-logs",
            icon: FileText,
          },
        ],
      },
      {
        id: "placement_ioc",
        label: "Thực tập IOC",
        icon: Layers,
        items: [
          {
            title: "Ghép thực tập & Đợt IOC",
            description: "Quản lý danh mục đợt thực tập IOC và ghép nối sinh viên vào doanh nghiệp",
            path: "/staff/placements",
            icon: UserCheck,
          },
          {
            title: "Đề xuất JD Nội bộ",
            description: "Quản lý toàn bộ JD thực tập nội bộ từ HR, Mentor và đề xuất gửi tới doanh nghiệp",
            path: "/staff/internal-proposals",
            icon: Send,
            badge: "Mới",
          },
          {
            title: "Trao đổi JD Nội bộ",
            description: "Kênh nhắn tin realtime (Zalo) cho các JD đang trao đổi với HR & Mentor",
            path: "/staff/internal-discussions",
            icon: MessageSquare,
            badge: "Realtime",
          },
          {
            title: "Khiếu nại học viên IOC",
            description: "Thẩm định đơn khiếu nại từ HR, chuyển Mentor và phê duyệt thực thi phương án",
            path: "/staff/intern-complaints",
            icon: AlertOctagon,
            badge: "Mới",
          },
        ],
      },
      {
        id: "training_sync",
        label: "Đào tạo & Dữ liệu",
        icon: GraduationCap,
        items: [
          {
            title: "Đào tạo bổ sung",
            description: "Theo dõi tiến độ học bổ sung theo lớp, khoá",
            path: "/staff/upskilling",
            icon: GraduationCap,
          },
          {
            title: "Quản lý mẫu đánh giá",
            description: "Soạn thảo khung tiêu chí Thực tập IOC và Phỏng vấn cho Mentor",
            path: "/staff/evaluation-templates",
            icon: ClipboardCheck,
          },
          {
            title: "Đồng bộ dữ liệu LMS/EXAM/PM",
            description: "Kéo dữ liệu học tập, thi cử và can thiệp sửa tay",
            path: "/staff/sync",
            icon: RefreshCw,
            badge: "HOT",
          },
        ],
      },
    ],
  },

  ADMIN: {
    brandTitle: "Rikkei Jobs",
    brandSubtitle: "Cổng Quản Trị Hệ Thống",
    homePath: ROLE_DEFAULT_HOME_PATHS.ADMIN,
    roleDisplayName: "Quản Trị Viên",
    roleBadgeText: "Toàn quyền quản trị hệ thống",
    drawerTitle: "Menu Quản Trị Viên",
    profileAction: {
      label: "Dashboard Tổng quan",
      path: "/admin/dashboard",
      icon: LayoutDashboard,
    },
    quickAction: {
      label: "Nhật ký Audit",
      path: "/admin/audit-logs",
      icon: ShieldCheck,
    },
    groups: [
      {
        id: "admin_system",
        label: "Hệ thống",
        icon: Settings,
        items: [
          {
            title: "Tổng quan Dashboard",
            description: "KPI toàn nền tảng, xu hướng ứng tuyển và cảnh báo vận hành",
            path: "/admin/dashboard",
            icon: LayoutDashboard,
          },
          {
            title: "Quản lý Tài khoản & Phân quyền",
            description: "Tạo tài khoản nội bộ, khóa/mở khóa, đổi quyền và xem lịch sử đăng nhập",
            path: "/admin/users",
            icon: Users,
          },
          {
            title: "Cấu hình AI",
            description: "Quản lý provider, model mặc định và hạn mức sử dụng AI",
            path: "/admin/ai-config",
            icon: Sparkles,
          },
          {
            title: "Cấu hình Tham số Vận hành",
            description: "Điều chỉnh hạn mức hệ thống, Feature Flags và chế độ bảo trì",
            path: "/admin/settings",
            icon: Sliders,
          },
          {
            title: "Thông báo toàn hệ thống",
            description: "Soạn thảo và phát thông báo In-app realtime theo vai trò",
            path: "/admin/announcements",
            icon: Send,
          },
        ],
      },
      {
        id: "admin_standards",
        label: "Kỹ năng & Mẫu",
        icon: Sliders,
        items: [
          {
            title: "Quản trị Kỹ năng & Mẫu phiếu",
            description: "CRUD danh mục kỹ năng, trọng số tính điểm, mẫu phiếu và báo sai",
            path: "/admin/management",
            icon: Settings,
          },
          {
            title: "Quản lý Huy hiệu",
            description: "Thiết lập danh hiệu và điều kiện cấp huy hiệu năng lực",
            path: "/admin/badges",
            icon: Award,
          },
          {
            title: "Mẫu Email hệ thống",
            description: "Quản lý nội dung, biến động và xem trước các mẫu email tự động",
            path: "/admin/email-templates",
            icon: Mail,
          },
        ],
      },
      {
        id: "admin_operations",
        label: "Kiểm duyệt",
        icon: Building2,
        items: [
          {
            title: "Duyệt tin tuyển dụng",
            description: "Kiểm duyệt và xử lý leo thang tin tuyển dụng từ doanh nghiệp",
            path: "/staff/jobs",
            icon: Briefcase,
          },
          {
            title: "Doanh nghiệp & HR",
            description: "Quản lý đối tác doanh nghiệp và tài khoản HR",
            path: "/staff/companies",
            icon: Building2,
          },
          {
            title: "Duyệt hồ sơ ứng viên",
            description: "Rà soát và phê duyệt hồ sơ năng lực ứng viên",
            path: "/staff/candidates",
            icon: UserCheck,
          },
          {
            title: "Báo cáo tuyển dụng",
            description: "Thống kê tổng hợp hoạt động tuyển dụng toàn hệ thống",
            path: "/staff/reports",
            icon: BarChart3,
          },
          {
            title: "Khiếu nại học viên IOC",
            description: "Theo dõi và xử lý khiếu nại học viên thực tập nội bộ cùng Staff & Mentor",
            path: "/staff/intern-complaints",
            icon: AlertOctagon,
          },
          {
            title: "Nhật ký truy cập PII",
            description: "Tra cứu lịch sử truy cập thông tin liên hệ nhạy cảm",
            path: "/staff/contact-access-logs",
            icon: KeyRound,
          },
        ],
      },
      {
        id: "admin_audit",
        label: "Giám sát",
        icon: ShieldCheck,
        items: [
          {
            title: "Báo sai bằng chứng",
            description: "Xử lý khiếu nại và các bản ghi can thiệp điểm số",
            path: "/admin/overrides",
            icon: AlertOctagon,
          },
          {
            title: "Nhật ký Audit Log",
            description: "Truy vết toàn bộ thao tác hệ thống append-only",
            path: "/admin/audit-logs",
            icon: ShieldCheck,
          },
          {
            title: "Nhật ký AI",
            description: "Theo dõi chi phí, độ trễ và lịch sử gọi AI đã ẩn danh PII",
            path: "/admin/ai-logs",
            icon: BarChart3,
          },
          {
            title: "Giám sát hệ thống",
            description: "Theo dõi tài nguyên VPS, dịch vụ, AI Quota, Logs và cảnh báo",
            path: "/admin/monitoring",
            icon: Activity,
          },
        ],
      },
    ],
  },

  MENTOR: {
    brandTitle: "Rikkei Jobs",
    brandSubtitle: "Cổng Giảng Viên & Mentor",
    homePath: ROLE_DEFAULT_HOME_PATHS.MENTOR,
    roleDisplayName: "Giảng Viên / Mentor",
    roleBadgeText: "Chuyên gia đào tạo Rikkei",
    drawerTitle: "Menu Giảng Viên & Mentor",
    profileAction: {
      label: "Thực tập sinh của tôi",
      path: "/mentor/students",
      icon: Users,
    },
    quickAction: {
      label: "Tạo đánh giá mới",
      path: "/mentor/evaluations/create?mode=new",
      icon: FileEdit,
    },
    groups: [
      {
        id: "mentor_training",
        label: "Thực tập sinh IOC",
        icon: Users,
        items: [
          {
            title: "Dashboard & Thực tập sinh",
            description: "Theo dõi KPI, tiến độ task IOC, hạn đánh giá và lịch sử phiếu",
            path: "/mentor/students",
            icon: Users,
          },
          {
            title: "Đề xuất JD nội bộ với HR",
            description: "Trao đổi với HR và gửi danh sách ứng viên tham gia thực tập IOC nội bộ",
            path: "/mentor/internal-proposals",
            icon: Send,
            badge: "Mới",
          },
          {
            title: "Trao đổi JD Nội bộ",
            description: "Kênh nhắn tin realtime (Zalo) theo từng JD nội bộ với HR & Staff",
            path: "/mentor/internal-discussions",
            icon: MessageSquare,
            badge: "Realtime",
          },
          {
            title: "Khiếu nại học viên từ HR",
            description: "Xử lý khiếu nại đã được Staff duyệt và đề xuất phương án loại bỏ / thay thế học viên",
            path: "/mentor/intern-complaints",
            icon: AlertOctagon,
            badge: "Mới",
          },
        ],
      },
      {
        id: "mentor_evaluation",
        label: "Đánh giá năng lực",
        icon: ClipboardCheck,
        items: [
          {
            title: "Phiếu & Lịch đánh giá",
            description: "Tổng hợp phiếu chờ chấm, quá hạn, vòng phỏng vấn và lịch sử đã gửi",
            path: "/mentor/evaluations",
            icon: ClipboardCheck,
          },
          {
            title: "Khiếu nại bằng chứng",
            description: "Kiểm tra và xử lý các yêu cầu báo sai bằng chứng do Admin chuyển giao",
            path: "/mentor/reports",
            icon: AlertOctagon,
          },
        ],
      },
    ],
  },
};

function isPathActive(itemPath: string, pathname: string, search = ""): boolean {
  if (itemPath.includes("?")) {
    const [base, query] = itemPath.split("?");
    if (pathname !== base) return false;
    if (!search && query === "tab=dash-01") return true;
    return search === `?${query}`;
  }
  if (itemPath === "/candidate/career") {
    return (
      pathname === "/candidate/career" ||
      (pathname.startsWith("/candidate/career/") &&
        !pathname.startsWith("/candidate/career/interviews") &&
        !pathname.startsWith("/candidate/career/assistant"))
    );
  }
  if (itemPath === "/candidate/career/assistant") {
    return (
      pathname === "/candidate/career/assistant" ||
      pathname.startsWith("/candidate/career/assistant/")
    );
  }
  if (itemPath === "/candidate/interview-practice") {
    return (
      pathname === "/candidate/interview-practice" ||
      pathname.startsWith("/candidate/interview-practice/") ||
      pathname === "/candidate/career/interviews" ||
      pathname.startsWith("/candidate/career/interviews/")
    );
  }
  if (itemPath === "/hr/jobs") {
    return pathname === "/hr/jobs" || /^\/hr\/jobs\/[^/]+\/edit$/.test(pathname);
  }
  if (itemPath === "/hr/jobs/overview") {
    return (
      pathname === "/hr/jobs/overview" ||
      pathname.startsWith("/hr/jobs/overview/") ||
      /^\/hr\/jobs\/[^/]+\/candidates$/.test(pathname)
    );
  }
  return pathname === itemPath || (itemPath !== "/" && pathname.startsWith(`${itemPath}/`));
}

export function AppHeader() {
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const { user, isAuthenticated, logout } = useAuthStore();

  const routeKey = `${location.pathname}${location.search}`;
  const [openGroupState, setOpenGroupState] = useState<{ id: string; routeKey: string } | null>(null);
  const [userMenuRouteKey, setUserMenuRouteKey] = useState<string | null>(null);
  const [isChangePasswordOpen, setIsChangePasswordOpen] = useState(false);
  const [mobileMenuRouteKey, setMobileMenuRouteKey] = useState<string | null>(null);
  const [openMobileAccordion, setOpenMobileAccordion] = useState<string | null>(null);

  const openGroupId = openGroupState?.routeKey === routeKey ? openGroupState.id : null;
  const isUserMenuOpen = userMenuRouteKey === routeKey;
  const isMobileMenuOpen = mobileMenuRouteKey === routeKey;

  const setOpenGroupId = useCallback(
    (next: string | null | ((prev: string | null) => string | null)) => {
      setOpenGroupState((current) => {
        const prevId = current?.routeKey === routeKey ? current.id : null;
        const resolved = typeof next === "function" ? next(prevId) : next;
        return resolved ? { id: resolved, routeKey } : null;
      });
    },
    [routeKey]
  );

  const setIsUserMenuOpen = useCallback(
    (next: boolean | ((prev: boolean) => boolean)) => {
      setUserMenuRouteKey((current) => {
        const prevOpen = current === routeKey;
        const resolved = typeof next === "function" ? next(prevOpen) : next;
        return resolved ? routeKey : null;
      });
    },
    [routeKey]
  );

  const setIsMobileMenuOpen = useCallback(
    (next: boolean | ((prev: boolean) => boolean)) => {
      setMobileMenuRouteKey((current) => {
        const prevOpen = current === routeKey;
        const resolved = typeof next === "function" ? next(prevOpen) : next;
        return resolved ? routeKey : null;
      });
    },
    [routeKey]
  );

  const navRef = useRef<HTMLElement>(null);
  const userMenuRef = useRef<HTMLDivElement>(null);
  const closeTimerRef = useRef<number | null>(null);

  // Xác định cấu hình theo vai trò người dùng (mặc định CANDIDATE)
  const currentRole = (normalizeRole(user?.role) as Role) || "CANDIDATE";
  const roleConfig = useMemo(() => {
    return ROLE_NAV_CONFIGS[currentRole] || ROLE_NAV_CONFIGS.CANDIDATE;
  }, [currentRole]);

  const isCandidate = currentRole === "CANDIDATE";

  const clearCloseTimer = useCallback(() => {
    if (closeTimerRef.current !== null) {
      window.clearTimeout(closeTimerRef.current);
      closeTimerRef.current = null;
    }
  }, []);

  const scheduleCloseDropdown = useCallback(() => {
    clearCloseTimer();
    closeTimerRef.current = window.setTimeout(() => {
      setOpenGroupState(null);
      closeTimerRef.current = null;
    }, 140);
  }, [clearCloseTimer]);

  useEffect(() => {
    return () => {
      clearCloseTimer();
    };
  }, [clearCloseTimer]);

  // Đóng dropdown khi click ra ngoài hoặc nhấn phím Escape
  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      const target = e.target as Node;
      if (userMenuRef.current && !userMenuRef.current.contains(target)) {
        setUserMenuRouteKey(null);
      }
      if (navRef.current && !navRef.current.contains(target)) {
        setOpenGroupState(null);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setOpenGroupState(null);
        setUserMenuRouteKey(null);
        setMobileMenuRouteKey(null);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, []);

  // Khóa cuộn nền khi Mobile Drawer đang mở
  useEffect(() => {
    if (!isMobileMenuOpen) return;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = prevOverflow;
    };
  }, [isMobileMenuOpen]);

  // Đếm số lượng việc làm đã lưu (chỉ bật với ứng viên)
  const { data: savedJobsRes } = useQuery({
    queryKey: candidateKeys.jobs.saved(),
    queryFn: () =>
      candidateJobsApi.getSavedJobs().catch(() => ({ success: true, statusCode: 200, message: "", data: [] })),
    staleTime: 30 * 1000,
    retry: false,
    enabled: isAuthenticated && isCandidate && !user?.mustChangePassword,
  });

  const savedCount = useMemo(() => {
    if (Array.isArray(savedJobsRes?.data)) return savedJobsRes.data.length;
    if (Array.isArray(savedJobsRes)) return savedJobsRes.length;
    return 0;
  }, [savedJobsRes]);

  // Prefetch dữ liệu khi người dùng hover vào menu
  const prefetchSavedJobs = useCallback(() => {
    if (!isCandidate) return;
    queryClient.prefetchQuery({
      queryKey: candidateKeys.jobs.saved(),
      queryFn: () =>
        candidateJobsApi.getSavedJobs().catch(() => ({ success: true, statusCode: 200, message: "", data: [] })),
      staleTime: 30 * 1000,
    });
  }, [queryClient, isCandidate]);

  const prefetchJobs = useCallback(() => {
    if (!isCandidate) return;
    queryClient.prefetchQuery({
      queryKey: candidateKeys.jobs.list(),
      queryFn: () => jobsApi.getJobs().catch(() => null),
      staleTime: 5 * 60 * 1000,
    });
  }, [queryClient, isCandidate]);

  const handleLogout = () => {
    logout();
    setIsUserMenuOpen(false);
    navigate("/login", { replace: true, state: null });
  };

  const isGroupActive = useCallback(
    (group: NavGroup) => {
      return group.items.some((item) => isPathActive(item.path, location.pathname, location.search));
    },
    [location.pathname, location.search]
  );

  const handleOpenMobileMenu = () => {
    const activeGroup = roleConfig.groups.find((g) => isGroupActive(g));
    setOpenMobileAccordion(activeGroup?.id ?? roleConfig.groups[0]?.id ?? null);
    setIsMobileMenuOpen(true);
  };

  const QuickActionIcon = roleConfig.quickAction?.icon;

  return (
    <>
      <header className="sticky top-0 z-40 h-16 shrink-0 bg-surface/95 backdrop-blur-md border-b border-border shadow-xs">
        <div className="max-w-[1600px] mx-auto h-full px-3 sm:px-6 lg:px-8 flex items-center justify-between gap-2 sm:gap-3">
          {/* 1. Left: Brand Logo & Mobile Trigger */}
          <div className="flex items-center gap-2 sm:gap-3 shrink-0 min-w-0">
            <button
              type="button"
              onClick={handleOpenMobileMenu}
              aria-label="Mở menu"
              aria-expanded={isMobileMenuOpen}
              className="min-h-10 min-w-10 flex items-center justify-center -ml-1 text-muted hover:text-foreground hover:bg-background rounded-lg lg:hidden transition-colors cursor-pointer"
            >
              <Menu className="h-5 w-5" />
            </button>

            <Link to={roleConfig.homePath} className="flex items-center gap-2 sm:gap-2.5 group min-w-0">
              <div className="w-9 h-9 rounded-xl bg-primary flex items-center justify-center text-white font-extrabold text-base shadow-xs group-hover:bg-primary-hover transition-colors shrink-0">
                RJ
              </div>
              <div className="flex flex-col min-w-0">
                <span className="font-extrabold text-base text-foreground tracking-tight leading-tight whitespace-nowrap">
                  Rikkei <span className="text-primary">Jobs</span>
                </span>
                <span className="hidden sm:block text-[10px] text-muted font-medium tracking-wider uppercase truncate max-w-[180px] md:max-w-none">
                  {roleConfig.brandSubtitle}
                </span>
              </div>
            </Link>
          </div>

        {/* 2. Center: Desktop Top Navigation (hỗ trợ cả hover, click & bàn phím) */}
        <nav
          ref={navRef}
          aria-label="Điều hướng chính"
          className="hidden lg:flex items-center gap-1 xl:gap-1.5 min-w-0"
        >
          {roleConfig.groups.map((group, groupIndex) => {
            const active = isGroupActive(group);
            const isOpen = openGroupId === group.id;
            const IconComponent = group.icon;
            const isMultiCol = group.items.length >= 6;
            const alignRight =
              roleConfig.groups.length >= 4 && groupIndex >= roleConfig.groups.length - 1;
            const alignCenter =
              isMultiCol && !alignRight && groupIndex > 0 && groupIndex < roleConfig.groups.length - 1;

            return (
              <div
                key={group.id}
                className="relative py-4 shrink-0"
                onMouseEnter={() => {
                  clearCloseTimer();
                  setOpenGroupId(group.id);
                }}
                onMouseLeave={scheduleCloseDropdown}
              >
                {/* Menu Trigger Button */}
                <button
                  type="button"
                  title={group.label}
                  aria-haspopup="menu"
                  aria-expanded={isOpen}
                  onClick={() => {
                    clearCloseTimer();
                    setOpenGroupId((prev) => (prev === group.id ? null : group.id));
                  }}
                  className={cn(
                    "flex items-center gap-1.5 px-2.5 xl:px-3 py-1.5 rounded-lg text-xs font-semibold transition-all cursor-pointer whitespace-nowrap",
                    active || isOpen
                      ? "text-primary bg-primary-light/70 font-bold"
                      : "text-foreground/80 hover:text-primary hover:bg-background"
                  )}
                >
                  <IconComponent
                    className={cn(
                      "h-4 w-4 shrink-0 transition-colors",
                      active || isOpen ? "text-primary" : "text-muted"
                    )}
                  />
                  <span className="truncate max-w-[155px] xl:max-w-[200px]">{group.label}</span>
                  <ChevronDown
                    className={cn(
                      "h-3.5 w-3.5 shrink-0 text-muted transition-transform duration-200",
                      isOpen && "text-primary rotate-180"
                    )}
                  />
                </button>

                {/* Dropdown panel có giới hạn chiều cao & hỗ trợ 2 cột cho nhóm nhiều mục */}
                <div
                  role="menu"
                  aria-label={group.label}
                  className={cn(
                    "absolute top-[calc(100%-8px)] rounded-2xl bg-surface border border-border shadow-xl p-2 z-50 max-h-[calc(100vh-5rem)] overflow-y-auto transition-all duration-150",
                    isMultiCol ? "w-[540px]" : "w-80",
                    alignRight ? "right-0" : alignCenter ? "left-1/2 -translate-x-1/2" : "left-0",
                    isOpen
                      ? "opacity-100 translate-y-0 visible pointer-events-auto"
                      : "opacity-0 translate-y-1.5 invisible pointer-events-none"
                  )}
                >
                  <div className={cn(isMultiCol ? "grid grid-cols-2 gap-1" : "space-y-1")}>
                    {group.items.map((item) => {
                      const isItemActive = isPathActive(item.path, location.pathname, location.search);
                      const ItemIcon = item.icon;

                      return (
                        <Link
                          key={item.path}
                          role="menuitem"
                          to={item.path}
                          onClick={() => setOpenGroupId(null)}
                          onMouseEnter={() => {
                            if (item.path === "/candidate/jobs/saved") prefetchSavedJobs();
                            else if (item.path === "/candidate/jobs") prefetchJobs();
                          }}
                          className={cn(
                            "flex items-start gap-3 p-2.5 rounded-xl transition-all group/item",
                            isItemActive
                              ? "bg-primary-light text-primary"
                              : "hover:bg-background text-foreground"
                          )}
                        >
                          <div
                            className={cn(
                              "p-2 rounded-lg shrink-0 mt-0.5 transition-colors",
                              isItemActive
                                ? "bg-primary text-white shadow-xs"
                                : "bg-background text-muted group-hover/item:bg-primary-light group-hover/item:text-primary"
                            )}
                          >
                            <ItemIcon className="h-4 w-4" />
                          </div>

                          <div className="flex-1 min-w-0">
                            <div className="flex items-center gap-1.5">
                              <span
                                className={cn(
                                  "text-xs font-semibold truncate",
                                  isItemActive ? "text-primary font-bold" : "group-hover/item:text-primary"
                                )}
                              >
                                {item.title}
                              </span>
                              {item.badge && (
                                <span className="shrink-0 text-[10px] font-bold px-1.5 py-0.5 rounded bg-warning-light text-warning">
                                  {item.badge}
                                </span>
                              )}
                            </div>
                            <p className="text-[11px] text-muted line-clamp-1 mt-0.5 leading-relaxed">
                              {item.description}
                            </p>
                          </div>
                        </Link>
                      );
                    })}
                  </div>
                </div>
              </div>
            );
          })}
        </nav>

        {/* 3. Right: Quick Actions, Notifications & User Profile */}
        <div className="flex items-center gap-2 sm:gap-3 shrink-0">
          {/* Quick CTA Button theo vai trò */}
          {roleConfig.quickAction && QuickActionIcon && (
            <Link
              to={roleConfig.quickAction.path}
              className="hidden md:inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold text-primary bg-primary-light/80 hover:bg-primary hover:text-white border border-primary-border transition-colors shadow-2xs whitespace-nowrap"
            >
              <QuickActionIcon className="h-3.5 w-3.5" />
              <span>{roleConfig.quickAction.label}</span>
            </Link>
          )}

          {/* Nút Việc làm đã lưu (Dành cho CANDIDATE) kèm badge số lượng */}
          {isCandidate && (
            <Link
              to="/candidate/jobs/saved"
              aria-label={savedCount > 0 ? `Việc làm đã lưu (${savedCount})` : "Việc làm đã lưu"}
              onMouseEnter={prefetchSavedJobs}
              className={cn(
                "relative p-2 rounded-lg transition-colors cursor-pointer flex items-center justify-center",
                location.pathname === "/candidate/jobs/saved"
                  ? "bg-primary-light text-primary"
                  : savedCount > 0
                    ? "text-primary hover:bg-primary-light/70"
                    : "text-muted hover:text-foreground hover:bg-background"
              )}
              title={savedCount > 0 ? `Việc làm đã lưu (${savedCount})` : "Việc làm đã lưu"}
            >
              <Heart
                className={cn(
                  "h-5 w-5 transition-colors",
                  savedCount > 0 ? "fill-primary text-primary" : ""
                )}
              />
              {savedCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 min-w-[18px] h-[18px] px-1 rounded-full bg-primary text-white text-[10px] font-bold leading-none flex items-center justify-center shadow-xs">
                  {savedCount > 99 ? "99+" : savedCount}
                </span>
              )}
            </Link>
          )}

          {/* Chuông thông báo */}
          <NotificationBell />

          {/* User Account Dropdown */}
          {isAuthenticated && user ? (
            <div className="relative" ref={userMenuRef}>
              <button
                type="button"
                aria-haspopup="menu"
                aria-expanded={isUserMenuOpen}
                onClick={() => setIsUserMenuOpen((prev) => !prev)}
                className="flex items-center gap-2 p-1 pr-2 rounded-xl hover:bg-background transition-colors cursor-pointer border border-transparent hover:border-border"
              >
                {user.avatarUrl ? (
                  <img
                    src={user.avatarUrl}
                    alt={user.fullName}
                    className="w-8 h-8 rounded-full object-cover border border-border"
                  />
                ) : (
                  <div className="w-8 h-8 rounded-full bg-primary-light text-primary font-bold text-xs flex items-center justify-center border border-primary-border">
                    {user.fullName ? user.fullName.slice(0, 2).toUpperCase() : "U"}
                  </div>
                )}

                <div className="hidden md:flex flex-col text-left">
                  <span className="text-xs font-semibold text-foreground truncate max-w-[120px]">
                    {user.fullName}
                  </span>
                  <span className="text-[10px] text-muted truncate max-w-[120px]">
                    {roleConfig.roleDisplayName}
                  </span>
                </div>

                <ChevronDown
                  className={cn(
                    "h-3.5 w-3.5 text-muted hidden sm:block transition-transform duration-200",
                    isUserMenuOpen && "rotate-180"
                  )}
                />
              </button>

              {/* User Dropdown */}
              {isUserMenuOpen && (
                <div
                  role="menu"
                  className="absolute right-0 mt-2 w-[min(16rem,calc(100vw-1.5rem))] rounded-2xl bg-surface border border-border shadow-xl py-2 z-50 animate-in fade-in zoom-in-95 duration-150"
                >
                  <div className="px-4 py-3 border-b border-border-subtle">
                    <p className="text-xs font-bold text-foreground truncate">{user.fullName}</p>
                    <p className="text-[11px] text-muted truncate mt-0.5">{user.email}</p>
                    <div className="mt-2 flex items-center gap-1.5">
                      <span className="text-[10px] font-semibold px-2 py-0.5 rounded-full bg-primary-light text-primary flex items-center gap-1">
                        <CheckCircle2 className="h-3 w-3" />
                        {roleConfig.roleBadgeText}
                      </span>
                    </div>
                  </div>

                  <div className="py-1">
                    <Link
                      role="menuitem"
                      to={roleConfig.profileAction.path}
                      onClick={() => setIsUserMenuOpen(false)}
                      className="flex items-center gap-2.5 px-4 py-2 text-xs text-foreground hover:bg-background transition-colors"
                    >
                      <roleConfig.profileAction.icon className="h-4 w-4 text-muted" />
                      <span>{roleConfig.profileAction.label}</span>
                    </Link>

                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setIsUserMenuOpen(false);
                        setIsChangePasswordOpen(true);
                      }}
                      className="w-full flex items-center gap-2.5 px-4 py-2 text-xs text-foreground hover:bg-background transition-colors cursor-pointer text-left"
                    >
                      <KeyRound className="h-4 w-4 text-muted" />
                      <span>Thay đổi mật khẩu</span>
                    </button>
                  </div>

                  <div className="border-t border-border-subtle pt-1">
                    <button
                      type="button"
                      role="menuitem"
                      onClick={handleLogout}
                      className="w-full flex items-center gap-2.5 px-4 py-2 text-xs text-danger hover:bg-danger-light transition-colors cursor-pointer text-left"
                    >
                      <LogOut className="h-4 w-4" />
                      <span>Đăng xuất</span>
                    </button>
                  </div>
                </div>
              )}
            </div>
          ) : (
            <Link
              to="/login"
              className="px-3.5 py-1.5 text-xs font-semibold text-white bg-primary hover:bg-primary-hover rounded-lg transition-colors shadow-xs"
            >
              Đăng nhập
            </Link>
          )}
        </div>
      </div>
      </header>

      {/* Change Password Modal (dùng chung cho cả Desktop dropdown và Mobile Drawer) */}
      {isAuthenticated && user && (
        <ChangePasswordModal
          isOpen={isChangePasswordOpen}
          onClose={() => setIsChangePasswordOpen(false)}
        />
      )}

      {/* 4. Mobile Drawer Overlay — Portal ra document.body để tránh bị backdrop-blur/z-index của header kẹp hoặc trang chính chồng đè */}
      {isMobileMenuOpen &&
        typeof document !== "undefined" &&
        createPortal(
          <div className="fixed inset-0 z-[100] lg:hidden" role="dialog" aria-modal="true" aria-label={roleConfig.drawerTitle}>
            {/* Backdrop */}
            <div
              className="fixed inset-0 bg-slate-900/50 backdrop-blur-xs transition-opacity"
              onClick={() => setIsMobileMenuOpen(false)}
            />

            {/* Drawer Content */}
            <div className="fixed inset-y-0 left-0 h-[100dvh] w-[min(20.5rem,88vw)] bg-surface border-r border-border shadow-2xl flex flex-col z-10 animate-in slide-in-from-left duration-200">
              {/* Header */}
              <div className="h-16 px-4 border-b border-border flex items-center justify-between shrink-0">
                <Link
                  to={roleConfig.homePath}
                  onClick={() => setIsMobileMenuOpen(false)}
                  className="flex items-center gap-2.5 min-w-0"
                >
                  <div className="w-8 h-8 rounded-lg bg-primary text-white font-bold flex items-center justify-center text-sm shrink-0">
                    RJ
                  </div>
                  <div className="flex flex-col min-w-0">
                    <span className="font-bold text-sm text-foreground truncate">{roleConfig.drawerTitle}</span>
                    <span className="text-[10px] text-muted truncate">{roleConfig.brandSubtitle}</span>
                  </div>
                </Link>
                <button
                  type="button"
                  aria-label="Đóng menu"
                  onClick={() => setIsMobileMenuOpen(false)}
                  className="min-h-10 min-w-10 flex items-center justify-center -mr-1.5 text-muted hover:text-foreground hover:bg-background rounded-lg cursor-pointer transition-colors"
                >
                  <X className="h-5 w-5" />
                </button>
              </div>

              {/* User Summary Card */}
              {isAuthenticated && user && (
                <div className="px-3.5 py-3 border-b border-border bg-background/60 shrink-0">
                  <div className="flex items-center gap-3">
                    {user.avatarUrl ? (
                      <img
                        src={user.avatarUrl}
                        alt={user.fullName}
                        className="w-10 h-10 rounded-full object-cover border border-border shrink-0"
                      />
                    ) : (
                      <div className="w-10 h-10 rounded-full bg-primary-light text-primary font-bold text-xs flex items-center justify-center border border-primary-border shrink-0">
                        {user.fullName ? user.fullName.slice(0, 2).toUpperCase() : "U"}
                      </div>
                    )}
                    <div className="min-w-0 flex-1">
                      <p className="text-xs font-bold text-foreground truncate">{user.fullName}</p>
                      <p className="text-[11px] text-muted truncate">{user.email}</p>
                      <span className="mt-1 inline-flex items-center gap-1 text-[10px] font-semibold px-2 py-0.5 rounded-full bg-primary-light text-primary">
                        <CheckCircle2 className="h-3 w-3 shrink-0" />
                        <span className="truncate">{roleConfig.roleDisplayName}</span>
                      </span>
                    </div>
                  </div>
                </div>
              )}

              {/* Quick Action Button for Mobile */}
              {roleConfig.quickAction ? (
                <div className="px-3.5 pt-3 shrink-0">
                  <Link
                    to={roleConfig.quickAction.path}
                    onClick={() => setIsMobileMenuOpen(false)}
                    className="w-full min-h-[42px] flex items-center justify-center gap-2 px-3 py-2 rounded-xl text-xs font-bold text-white bg-primary hover:bg-primary-hover shadow-xs transition-colors"
                  >
                    <roleConfig.quickAction.icon className="h-4 w-4 shrink-0" />
                    <span>{roleConfig.quickAction.label}</span>
                  </Link>
                </div>
              ) : (
                isCandidate && (
                  <div className="px-3.5 pt-3 shrink-0">
                    <Link
                      to="/candidate/jobs/saved"
                      onClick={() => setIsMobileMenuOpen(false)}
                      className="w-full min-h-[42px] flex items-center justify-between px-3.5 py-2 rounded-xl text-xs font-semibold text-primary bg-primary-light/80 hover:bg-primary-light border border-primary-border transition-colors"
                    >
                      <span className="flex items-center gap-2">
                        <Heart className={cn("h-4 w-4", savedCount > 0 && "fill-primary")} />
                        <span>Việc làm đã lưu</span>
                      </span>
                      <span className="text-[11px] font-bold px-2 py-0.5 rounded-full bg-primary text-white">
                        {savedCount > 99 ? "99+" : savedCount}
                      </span>
                    </Link>
                  </div>
                )
              )}

              {/* Accordion Menu List */}
              <div className="flex-1 overflow-y-auto overscroll-contain p-3.5 space-y-2.5">
                {roleConfig.groups.map((group) => {
                  const isOpen = openMobileAccordion === group.id;
                  const activeGroup = isGroupActive(group);
                  const IconComponent = group.icon;

                  return (
                    <div key={group.id} className="border border-border rounded-xl overflow-hidden">
                      <button
                        type="button"
                        aria-expanded={isOpen}
                        onClick={() => setOpenMobileAccordion(isOpen ? null : group.id)}
                        className={cn(
                          "w-full min-h-[44px] flex items-center justify-between px-3.5 py-2.5 text-xs font-bold transition-colors cursor-pointer",
                          activeGroup
                            ? "bg-primary-light/60 text-primary"
                            : "bg-background text-foreground hover:bg-border-subtle"
                        )}
                      >
                        <div className="flex items-center gap-2.5 min-w-0">
                          <IconComponent className="h-4 w-4 text-primary shrink-0" />
                          <span className="text-left leading-snug">{group.label}</span>
                        </div>
                        <ChevronDown
                          className={cn("h-4 w-4 text-muted shrink-0 transition-transform", isOpen && "rotate-180")}
                        />
                      </button>

                      {isOpen && (
                        <div className="p-1.5 space-y-1 bg-surface border-t border-border-subtle">
                          {group.items.map((item) => {
                            const isItemActive = isPathActive(item.path, location.pathname, location.search);
                            return (
                              <Link
                                key={item.path}
                                to={item.path}
                                onClick={() => setIsMobileMenuOpen(false)}
                                className={cn(
                                  "min-h-[42px] flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-medium transition-colors",
                                  isItemActive
                                    ? "bg-primary-light text-primary font-bold"
                                    : "text-foreground/85 hover:bg-background"
                                )}
                              >
                                <item.icon className="h-4 w-4 shrink-0" />
                                <span className="leading-snug flex-1">{item.title}</span>
                                {item.badge && (
                                  <span className="shrink-0 text-[9px] font-bold px-1.5 py-0.5 rounded bg-warning-light text-warning">
                                    {item.badge}
                                  </span>
                                )}
                              </Link>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>

              {/* Sticky Footer: Account Quick Actions */}
              <div className="border-t border-border p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] bg-surface shrink-0">
                {isAuthenticated && user ? (
                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={() => {
                        setIsMobileMenuOpen(false);
                        setIsChangePasswordOpen(true);
                      }}
                      className="min-h-[40px] flex items-center justify-center gap-1.5 px-3 py-2 rounded-xl text-xs font-semibold text-foreground bg-background hover:bg-border-subtle border border-border transition-colors cursor-pointer"
                    >
                      <KeyRound className="h-3.5 w-3.5 text-muted shrink-0" />
                      <span>Đổi mật khẩu</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setIsMobileMenuOpen(false);
                        handleLogout();
                      }}
                      className="min-h-[40px] flex items-center justify-center gap-1.5 px-3 py-2 rounded-xl text-xs font-semibold text-danger bg-danger-light/70 hover:bg-danger-light border border-danger/20 transition-colors cursor-pointer"
                    >
                      <LogOut className="h-3.5 w-3.5 shrink-0" />
                      <span>Đăng xuất</span>
                    </button>
                  </div>
                ) : (
                  <Link
                    to="/login"
                    onClick={() => setIsMobileMenuOpen(false)}
                    className="w-full min-h-[42px] flex items-center justify-center px-3 py-2 rounded-xl text-xs font-bold text-white bg-primary hover:bg-primary-hover transition-colors"
                  >
                    Đăng nhập
                  </Link>
                )}
              </div>
            </div>
          </div>,
          document.body
        )}
    </>
  );
}
