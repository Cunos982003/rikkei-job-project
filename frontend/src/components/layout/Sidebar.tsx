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
  X,
  Star,
  FileEdit,
  UserCheck,
  RefreshCw,
  Mail,
  BarChart3, // <-- BỔ SUNG ICON BÁO CÁO
  Kanban, // <-- ICON BẢNG KANBAN
  History,
  LayoutDashboard,
} from "lucide-react";
import { useAuthStore } from "../../store/useAuthStore";
import { useUiStore } from "../../store/useUiStore";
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
      { title: "CV của tôi", path: "/candidate/cv", icon: FileText },
      { title: "Cơ hội việc làm", path: "/candidate/jobs", icon: Briefcase },
      { title: "AI Career", path: "/candidate/career", icon: Sparkles },
      { title: "Đơn ứng tuyển của tôi", path: "/candidate/recruitments", icon: FileText },
      { title: "Lịch phỏng vấn", path: "/candidate/interviews", icon: CalendarCheck },
      { title: "Thư mời nhận việc", path: "/candidate/offers", icon: Gift },
      { title: "Học bổ sung LMS", path: "/candidate/learning", icon: GraduationCap },
      { title: "Lời mời ứng tuyển", path: "/candidate/invitations", icon: Mail },

      // DG-01: Đánh giá năng lực
      { title: "Đánh giá năng lực", path: "/profile/evaluations", icon: Star },
      { title: "Tự đánh giá", path: "/profile/self-assessment", icon: ClipboardCheck },
    ],
  },

  HR: {
    groupTitle: "Nhà Tuyển Dụng",
    items: [
      { title: "Hồ sơ công ty", path: "/hr/company", icon: Building2 },
      { title: "Tin tuyển dụng", path: "/hr/jobs", icon: Briefcase },
      { title: "Bảng Kanban Tuyển Dụng", path: "/hr/jobs", icon: Kanban },
      { title: "Đơn ứng tuyển", path: "/hr/applications", icon: FileText },
      { title: "Tìm kiếm ứng viên", path: "/hr/candidates", icon: Users },
      { title: "Phỏng vấn & Offer", path: "/hr/interviews", icon: CalendarCheck },
      { title: "Lịch sử phỏng vấn", path: "/hr/interview-history", icon: History },
      { title: "Thực tập IOC", path: "/hr/ioc", icon: Layers },
      { title: "Tổng quan JD", path: "/hr/jobs/overview", icon: Briefcase },

      // TT-02: BỔ SUNG NÚT THỰC TẬP SINH CỦA TÔI CHO HR
      { title: "Thực tập sinh của tôi", path: "/hr/interns", icon: Users },

      // UT-05: BỔ SUNG NÚT BÁO CÁO TUYỂN DỤNG CHO HR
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
      { title: "Bảng Kanban Tuyển Dụng", path: "/staff/jobs", icon: Kanban },
      { title: "Doanh nghiệp & HR", path: "/staff/companies", icon: Building2 },
      { title: "Quản lý đơn tuyển dụng", path: "/staff/recruitments", icon: FileText },
      { title: "Ghép đợt IOC", path: "/staff/ioc", icon: Layers },
      { title: "Mở khóa liên hệ PII", path: "/staff/unlock-contacts", icon: KeyRound },
      { title: "Ghép thực tập", path: "/staff/placements", icon: UserCheck },
      { title: "Đào tạo bổ sung", path: "/staff/upskilling", icon: GraduationCap },
      { title: "Đồng bộ dữ liệu", path: "/staff/sync", icon: RefreshCw },

      // UT-05: BỔ SUNG NÚT BÁO CÁO TUYỂN DỤNG CHO STAFF
      { title: "Báo cáo tuyển dụng", path: "/staff/reports", icon: BarChart3 },
    ],
  },

  ADMIN: {
    groupTitle: "Quản Trị Hệ Thống",
    items: [
      { title: "Tổng quan", path: "/admin/dashboard", icon: LayoutDashboard },
      { title: "Quản lý Admin", path: "/admin/management", icon: Sliders },
      { title: "Danh mục & Trọng số", path: "/admin/skills", icon: Sliders },
      { title: "Quản lý Huy hiệu", path: "/admin/badges", icon: Award },
      { title: "Cấu hình AI", path: "/admin/ai-config", icon: Sparkles },
      { title: "Nhật ký AI", path: "/admin/ai-logs", icon: BarChart3 },
      { title: "Báo sai bằng chứng", path: "/admin/overrides", icon: AlertOctagon },
      { title: "Nhật ký Audit Log", path: "/admin/audit-logs", icon: ShieldCheck },
      { title: "Đồng bộ dữ liệu", path: "/staff/sync", icon: RefreshCw },
    ],
  },
};

export function Sidebar() {
  const { user } = useAuthStore();
  const { isSidebarOpen, isMobileSidebarOpen, closeMobileSidebar } = useUiStore();

  const role = user?.role || "CANDIDATE";
  const navConfig = ROLE_NAV_ITEMS[role] || ROLE_NAV_ITEMS.CANDIDATE;

  const renderNavLinks = () => (
    <div className="space-y-6">
      <div>
        <p
          className={cn(
            "text-[11px] font-semibold tracking-wider text-muted uppercase px-3 mb-2 transition-opacity",
            !isSidebarOpen && "lg:hidden"
          )}
        >
          {navConfig.groupTitle}
        </p>

        <nav className="space-y-1">
          {navConfig.items.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink
                key={item.path}
                to={item.path}
                onClick={closeMobileSidebar}
                title={item.title}
                className={({ isActive }) =>
                  cn(
                    "flex items-center gap-3 px-3 py-2.5 rounded-xl text-xs font-medium transition-all duration-150",
                    isActive
                      ? "bg-primary-light text-primary font-semibold shadow-2xs border border-primary-border"
                      : "text-foreground hover:bg-slate-100 hover:text-foreground",
                    !isSidebarOpen && "lg:justify-center lg:px-2.5"
                  )
                }
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span className={cn("truncate", !isSidebarOpen && "lg:hidden")}>
                  {item.title}
                </span>
              </NavLink>
            );
          })}
        </nav>
      </div>
    </div>
  );

  return (
    <>
      {/* 1. Desktop Sidebar */}
      <aside
        className={cn(
          "hidden lg:flex flex-col border-r border-border bg-surface shrink-0 transition-all duration-200 select-none",
          isSidebarOpen ? "w-64" : "w-20"
        )}
      >
        <div className="p-4 overflow-y-auto flex-1">
          {renderNavLinks()}
        </div>

        {/* Footer info in sidebar */}
        <div className={cn("p-4 border-t border-border-subtle text-[11px] text-muted", !isSidebarOpen && "hidden")}>
          <p className="font-medium text-foreground">Rikkei Jobs Platform</p>
          <p className="text-[10px] mt-0.5">Phiên bản 1.0 (MVP)</p>
        </div>
      </aside>

      {/* 2. Mobile Drawer Sidebar */}
      {isMobileSidebarOpen && (
        <div className="fixed inset-0 z-50 lg:hidden">
          {/* Backdrop */}
          <div
            className="fixed inset-0 bg-slate-900/50 backdrop-blur-xs transition-opacity"
            onClick={closeMobileSidebar}
          />

          {/* Drawer content */}
          <div className="relative w-72 max-w-[80vw] h-full bg-surface border-r border-border p-5 flex flex-col z-10 shadow-xl animate-in slide-in-from-left duration-200">
            <div className="flex items-center justify-between pb-4 border-b border-border-subtle mb-4">
              <div className="flex items-center gap-2">
                <div className="w-8 h-8 rounded-lg bg-primary flex items-center justify-center text-white font-bold text-sm">
                  RJ
                </div>
                <span className="font-bold text-sm text-foreground">
                  Rikkei <span className="text-primary">Jobs</span>
                </span>
              </div>
              <button
                type="button"
                onClick={closeMobileSidebar}
                aria-label="Đóng thanh điều hướng"
                className="p-1.5 text-muted hover:text-foreground hover:bg-slate-100 rounded-lg"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="overflow-y-auto flex-1">
              {renderNavLinks()}
            </div>
          </div>
        </div>
      )}
    </>
  );
}