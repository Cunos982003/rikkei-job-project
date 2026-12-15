import {
  Award,
  Bell,
  Briefcase,
  CalendarCheck,
  FileText,
  Gift,
  GraduationCap,
  UserCheck,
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

  if (upper.startsWith("INTERVIEW")) {
    return {
      icon: CalendarCheck,
      iconClass:
        "text-blue-600 bg-blue-50 dark:bg-blue-950/50 dark:text-blue-400 border border-blue-200 dark:border-blue-800/60",
    };
  }
  if (upper.startsWith("OFFER")) {
    return {
      icon: Gift,
      iconClass:
        "text-emerald-600 bg-emerald-50 dark:bg-emerald-950/50 dark:text-emerald-400 border border-emerald-200 dark:border-emerald-800/60",
    };
  }
  if (upper.startsWith("APPLICATION")) {
    return {
      icon: FileText,
      iconClass:
        "text-indigo-600 bg-indigo-50 dark:bg-indigo-950/50 dark:text-indigo-400 border border-indigo-200 dark:border-indigo-800/60",
    };
  }
  if (upper.startsWith("PROFILE") || upper.startsWith("CONTACT")) {
    return {
      icon: UserCheck,
      iconClass:
        "text-teal-600 bg-teal-50 dark:bg-teal-950/50 dark:text-teal-400 border border-teal-200 dark:border-teal-800/60",
    };
  }
  if (upper.startsWith("JOB")) {
    return {
      icon: Briefcase,
      iconClass:
        "text-amber-600 bg-amber-50 dark:bg-amber-950/50 dark:text-amber-400 border border-amber-200 dark:border-amber-800/60",
    };
  }
  if (upper.startsWith("MENTOR") || upper.startsWith("EVALUATION")) {
    return {
      icon: Award,
      iconClass:
        "text-violet-600 bg-violet-50 dark:bg-violet-950/50 dark:text-violet-400 border border-violet-200 dark:border-violet-800/60",
    };
  }
  if (upper.startsWith("LMS")) {
    return {
      icon: GraduationCap,
      iconClass:
        "text-cyan-600 bg-cyan-50 dark:bg-cyan-950/50 dark:text-cyan-400 border border-cyan-200 dark:border-cyan-800/60",
    };
  }

  return {
    icon: Bell,
    iconClass: "text-primary bg-primary-light border border-primary-border",
  };
}
