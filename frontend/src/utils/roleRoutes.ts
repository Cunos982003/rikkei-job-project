export type NormalizedUserRole = "CANDIDATE" | "HR" | "STAFF" | "MENTOR" | "ADMIN";

export function normalizeRoleName(role?: string | null): NormalizedUserRole {
  if (!role) return "CANDIDATE";
  const cleaned = role.replace(/^ROLE_/i, "").trim().toUpperCase();
  switch (cleaned) {
    case "HR":
    case "STAFF":
    case "MENTOR":
    case "ADMIN":
    case "CANDIDATE":
      return cleaned;
    default:
      return "CANDIDATE";
  }
}

export const ROLE_DEFAULT_HOME_PATHS: Record<NormalizedUserRole, string> = {
  CANDIDATE: "/candidate/jobs",
  HR: "/hr/jobs",
  STAFF: "/staff/reports",
  MENTOR: "/mentor/students",
  ADMIN: "/admin/dashboard",
};

/**
 * Trang mặc định ban đầu sau khi đăng nhập cho từng vai trò.
 */
export function getRoleDefaultHomePath(role?: string | null): string {
  return ROLE_DEFAULT_HOME_PATHS[normalizeRoleName(role)];
}
