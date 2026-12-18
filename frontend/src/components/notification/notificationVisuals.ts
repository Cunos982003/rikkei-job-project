import {
  AlertTriangle,
  Award,
  Bell,
  Bot,
  Briefcase,
  CalendarCheck,
  FileText,
  Flag,
  Gift,
  GraduationCap,
  Mail,
  Megaphone,
  MessageSquare,
  ShieldAlert,
  Trophy,
  UserCheck,
  Users,
} from "lucide-react";

export function formatRelativeTime(dateString: string): string {
  try {
    const date = new Date(dateString);
    if (isNaN(date.getTime())) return "";

    const now = new Date();
    const diffMs = now.getTime() - date.getTime();
    const diffSec = Math.floor(diffMs / 1000);
    const diffMin = Math.floor(diffSec / 60);
    const diffHour = Math.floor(diffMin / 60);
    const diffDay = Math.floor(diffHour / 24);

    if (diffSec < 60) return "Vừa xong";
    if (diffMin < 60) return `${diffMin} phút trước`;
    if (diffHour < 24) return `${diffHour} giờ trước`;
    if (diffDay < 7) return `${diffDay} ngày trước`;

    return formatExactDateTime(dateString);
  } catch {
    return "";
  }
}

export function formatExactDateTime(dateString: string): string {
  try {
    const date = new Date(dateString);
    if (isNaN(date.getTime())) return "";
    const day = String(date.getDate()).padStart(2, "0");
    const month = String(date.getMonth() + 1).padStart(2, "0");
    const year = date.getFullYear();
    const hours = String(date.getHours()).padStart(2, "0");
    const minutes = String(date.getMinutes()).padStart(2, "0");
    return `${day}/${month}/${year} ${hours}:${minutes}`;
  } catch {
    return "";
  }
}

export function getNotificationVisual(type: string) {
  const upper = (type || "").toUpperCase();

  if (upper === "JOB_INVITATION") {
    return {
      icon: Mail,
      iconClass:
        "text-sky-600 bg-sky-50 dark:bg-sky-950/50 dark:text-sky-400 border border-sky-200 dark:border-sky-800/60",
      label: "Lời mời ứng tuyển",
    };
  }
  if (upper === "INTERNAL_PROPOSAL") {
    return {
      icon: MessageSquare,
      iconClass:
        "text-purple-600 bg-purple-50 dark:bg-purple-950/50 dark:text-purple-400 border border-purple-200 dark:border-purple-800/60",
      label: "Đề xuất thực tập nội bộ",
    };
  }
  if (upper === "INTERN_COMPLAINT") {
    return {
      icon: AlertTriangle,
      iconClass:
        "text-rose-600 bg-rose-50 dark:bg-rose-950/50 dark:text-rose-400 border border-rose-200 dark:border-rose-800/60",
      label: "Khiếu nại thực tập sinh",
    };
  }
  if (upper === "VIOLATION_REPORT") {
    return {
      icon: ShieldAlert,
      iconClass:
        "text-red-600 bg-red-50 dark:bg-red-950/50 dark:text-red-400 border border-red-200 dark:border-red-800/60",
      label: "Báo cáo vi phạm",
    };
  }
  if (upper === "EVIDENCE_REPORT") {
    return {
      icon: Flag,
      iconClass:
        "text-orange-600 bg-orange-50 dark:bg-orange-950/50 dark:text-orange-400 border border-orange-200 dark:border-orange-800/60",
      label: "Báo cáo minh chứng",
    };
  }
  if (upper === "BADGE_UPDATED") {
    return {
      icon: Trophy,
      iconClass:
        "text-yellow-600 bg-yellow-50 dark:bg-yellow-950/50 dark:text-yellow-400 border border-yellow-200 dark:border-yellow-800/60",
      label: "Huy hiệu năng lực",
    };
  }
  if (upper === "INTERNSHIP_PLACEMENT") {
    return {
      icon: Users,
      iconClass:
        "text-teal-600 bg-teal-50 dark:bg-teal-950/50 dark:text-teal-400 border border-teal-200 dark:border-teal-800/60",
      label: "Phân bổ thực tập IOC",
    };
  }
  if (upper === "ACCOUNT_SECURITY") {
    return {
      icon: ShieldAlert,
      iconClass:
        "text-amber-700 bg-amber-50 dark:bg-amber-950/50 dark:text-amber-400 border border-amber-200 dark:border-amber-800/60",
      label: "Bảo mật tài khoản",
    };
  }
  if (upper === "LEARNING_MILESTONE") {
    return {
      icon: GraduationCap,
      iconClass:
        "text-cyan-600 bg-cyan-50 dark:bg-cyan-950/50 dark:text-cyan-400 border border-cyan-200 dark:border-cyan-800/60",
      label: "Lộ trình học tập",
    };
  }
  if (upper === "AI_ALERT") {
    return {
      icon: Bot,
      iconClass:
        "text-fuchsia-600 bg-fuchsia-50 dark:bg-fuchsia-950/50 dark:text-fuchsia-400 border border-fuchsia-200 dark:border-fuchsia-800/60",
      label: "Cảnh báo AI",
    };
  }
  if (upper === "SYSTEM_ANNOUNCEMENT") {
    return {
      icon: Megaphone,
      iconClass: "text-primary bg-primary-light border border-primary-border",
      label: "Thông báo hệ thống",
    };
  }
  if (upper.startsWith("INTERVIEW")) {
    return {
      icon: CalendarCheck,
      iconClass:
        "text-blue-600 bg-blue-50 dark:bg-blue-950/50 dark:text-blue-400 border border-blue-200 dark:border-blue-800/60",
      label: "Phỏng vấn",
    };
  }
  if (upper.startsWith("OFFER")) {
    return {
      icon: Gift,
      iconClass:
        "text-emerald-600 bg-emerald-50 dark:bg-emerald-950/50 dark:text-emerald-400 border border-emerald-200 dark:border-emerald-800/60",
      label: "Đề nghị tuyển dụng",
    };
  }
  if (upper.startsWith("APPLICATION")) {
    return {
      icon: FileText,
      iconClass:
        "text-indigo-600 bg-indigo-50 dark:bg-indigo-950/50 dark:text-indigo-400 border border-indigo-200 dark:border-indigo-800/60",
      label: "Hồ sơ ứng tuyển",
    };
  }
  if (upper.startsWith("PROFILE") || upper.startsWith("CONTACT")) {
    return {
      icon: UserCheck,
      iconClass:
        "text-teal-600 bg-teal-50 dark:bg-teal-950/50 dark:text-teal-400 border border-teal-200 dark:border-teal-800/60",
      label: "Hồ sơ & Liên hệ",
    };
  }
  if (upper.startsWith("JOB")) {
    return {
      icon: Briefcase,
      iconClass:
        "text-amber-600 bg-amber-50 dark:bg-amber-950/50 dark:text-amber-400 border border-amber-200 dark:border-amber-800/60",
      label: "Tin tuyển dụng",
    };
  }
  if (upper.startsWith("MENTOR") || upper.startsWith("EVALUATION")) {
    return {
      icon: Award,
      iconClass:
        "text-violet-600 bg-violet-50 dark:bg-violet-950/50 dark:text-violet-400 border border-violet-200 dark:border-violet-800/60",
      label: "Đánh giá Mentor",
    };
  }
  if (upper.startsWith("LMS")) {
    return {
      icon: GraduationCap,
      iconClass:
        "text-cyan-600 bg-cyan-50 dark:bg-cyan-950/50 dark:text-cyan-400 border border-cyan-200 dark:border-cyan-800/60",
      label: "Đồng bộ LMS",
    };
  }

  return {
    icon: Bell,
    iconClass: "text-primary bg-primary-light border border-primary-border",
    label: "Thông báo",
  };
}
