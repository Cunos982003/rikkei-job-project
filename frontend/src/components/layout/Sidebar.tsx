import { NavLink } from "react-router-dom";
import {
  Award,
  Briefcase,
  FileText,
  GraduationCap,
  Building2,
  Users,
  CalendarCheck,
  Layers,
  ClipboardCheck,
  CheckSquare,
  KeyRound,
  Sliders,
  AlertOctagon,
  ShieldCheck,
  Sparkles,
  Gift,
  Star,
  FileEdit,
  UserCheck,
  RefreshCw,
  BarChart3, // Icon cho Báo cáo
  Bell,      // Icon cho thông báo
} from "lucide-react";
import { useAuthStore } from "../../store/useAuthStore";
import { cn } from "../../utils/cn";
import type { Role } from "../../api/endpoints/auth.api";

interface NavItem {
  title: string;
  path: string;
  icon: React.ComponentType<{ className?: string }>;
}

const ROLE_NAV_ITEMS: Record<Role, { groupTitle: string; items: NavItem[] }> = {
  CANDIDATE: {
    groupTitle: "Ứng Viên & Học Viên",
    items: [
      { title: "Hồ sơ kỹ năng", path: "/candidate/profile", icon: Award },
      { title: "Cơ hội việc làm", path: "/candidate/jobs", icon: Briefcase },
      { title: "AI Career", path: "/candidate/career", icon: Sparkles },
      { title: "Đơn ứng tuyển của tôi", path: "/candidate/recruitments", icon: FileText },
      { title: "Lịch phỏng vấn", path: "/candidate/interviews", icon: CalendarCheck },
      { title: "Thư mời nhận việc", path: "/candidate/offers", icon: Gift },
      { title: "Học bổ sung LMS", path: "/candidate/learning", icon: GraduationCap },
      { title: "Đánh giá năng lực", path: "/profile/evaluations", icon: Star },
      { title: "Tự đánh giá", path: "/profile/self-assessment", icon: ClipboardCheck },
    ],
  },

  HR: {
    groupTitle: "Nhà Tuyển Dụng",
    items: [
      { title: "Hồ sơ công ty", path: "/hr/company", icon: Building2 },
      { title: "Tin tuyển dụng", path: "/hr/jobs", icon: Briefcase },
      { title: "Đơn ứng tuyển", path: "/hr/applications", icon: FileText },
      { title: "Tìm kiếm ứng viên", path: "/hr/candidates", icon: Users },
      { title: "Phỏng vấn & Offer", path: "/hr/interviews", icon: CalendarCheck },
      { title: "Thực tập IOC", path: "/hr/ioc", icon: Layers },
      { title: "Thực tập sinh của tôi", path: "/hr/interns", icon: Users },
      // UT-05: BÁO CÁO TUYỂN DỤNG
      { title: "Báo cáo tuyển dụng", path: "/hr/reports", icon: BarChart3 },
    ],
  },

  MENTOR: {
    groupTitle: "Giảng Viên / Mentor",
    items: [
      { title: "Thực tập sinh IOC", path: "/mentor/students", icon: Users },
      { title: "Phiếu đánh giá", path: "/mentor/evaluations", icon: ClipboardCheck },
      { title: "Tạo đánh giá", path: "/mentor/evaluations/create", icon: FileEdit },
    ],
  },

  STAFF: {
    groupTitle: "Cán Bộ Vận Hành",
    items: [
      { title: "Duyệt hồ sơ ứng viên", path: "/staff/candidates", icon: ClipboardCheck },
      { title: "Duyệt tin tuyển dụng", path: "/staff/jobs", icon: CheckSquare },
      { title: "Doanh nghiệp & HR", path: "/staff/companies", icon: Building2 },
      { title: "Quản lý đơn tuyển dụng", path: "/staff/recruitments", icon: FileText },
      { title: "Ghép đợt IOC", path: "/staff/ioc", icon: Layers },
      { title: "Mở khóa liên hệ PII", path: "/staff/unlock-contacts", icon: KeyRound },
      { title: "Ghép thực tập", path: "/staff/placements", icon: UserCheck },
      { title: "Đào tạo bổ sung", path: "/staff/upskilling", icon: GraduationCap },
      { title: "Đồng bộ dữ liệu", path: "/staff/sync", icon: RefreshCw },
      // UT-05: BÁO CÁO TUYỂN DỤNG
      { title: "Báo cáo tuyển dụng", path: "/staff/reports", icon: BarChart3 },
    ],
  },

  ADMIN: {
    groupTitle: "Quản Trị Hệ Thống",
    items: [
      { title: "Danh mục & Trọng số", path: "/admin/skills", icon: Sliders },
      { title: "Quản lý Huy hiệu", path: "/admin/badges", icon: Award },
      { title: "Báo sai bằng chứng", path: "/admin/overrides", icon: AlertOctagon },
      { title: "Nhật ký Audit Log", path: "/admin/audit-logs", icon: ShieldCheck },
    ],
  },
};

export function Sidebar() {
  const { user } = useAuthStore();
  const role = user?.role || "CANDIDATE";
  const navConfig = ROLE_NAV_ITEMS[role] || ROLE_NAV_ITEMS.CANDIDATE;

  return (
      <header className="sticky top-0 z-50 w-full bg-white border-b border-border shadow-sm">
        <div className="flex h-16 items-center px-4 md:px-6 gap-6 max-w-[1600px] mx-auto">

          {/* Logo */}
          <div className="flex items-center gap-2 shrink-0">
            <div className="w-9 h-9 rounded-lg bg-red-600 flex items-center justify-center text-white font-bold text-lg">
              RJ
            </div>
            <div className="hidden sm:block">
              <h1 className="font-bold text-gray-900 leading-tight">Rikkei Jobs</h1>
              <p className="text-[10px] text-gray-500 uppercase tracking-wider">Xác thực năng lực</p>
            </div>
          </div>

          {/* Thanh Menu Ngang */}
          <nav className="flex-1 flex items-center gap-1 overflow-x-auto no-scrollbar py-2">
            {navConfig.items.map((item) => {
              const Icon = item.icon;
              return (
                  <NavLink
                      key={item.path}
                      to={item.path}
                      title={item.title}
                      className={({ isActive }) =>
                          cn(
                              "flex items-center gap-2 px-3 py-2 rounded-lg text-sm font-medium transition-all whitespace-nowrap",
                              isActive
                                  ? "bg-red-50 text-red-600 font-semibold"
                                  : "text-gray-600 hover:bg-gray-100 hover:text-gray-900"
                          )
                      }
                  >
                    <Icon className="h-4 w-4 shrink-0" />
                    <span>{item.title}</span>
                  </NavLink>
              );
            })}
          </nav>

          {/* User Actions */}
          <div className="flex items-center gap-4 shrink-0">
            <button className="p-2 text-gray-500 hover:bg-gray-100 rounded-full relative">
              <Bell className="h-5 w-5" />
              <span className="absolute top-1.5 right-1.5 w-2 h-2 bg-red-500 rounded-full border-2 border-white"></span>
            </button>
            <div className="flex items-center gap-2 border-l pl-4 border-gray-200 cursor-pointer">
              <div className="w-8 h-8 rounded-full bg-red-100 flex items-center justify-center text-red-600 font-bold text-sm">
                {role.substring(0, 2).toUpperCase()}
              </div>
              <div className="hidden md:block text-sm">
                <p className="font-semibold text-gray-900 leading-tight">{user?.fullName || "Người dùng"}</p>
                <p className="text-xs text-gray-500">{user?.email}</p>
              </div>
            </div>
          </div>

        </div>
      </header>
  );
}