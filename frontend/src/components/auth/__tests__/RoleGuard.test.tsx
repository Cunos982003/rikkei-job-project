import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import { RoleGuard } from "@/components/auth/RoleGuard";
import { useAuthStore } from "@/store/useAuthStore";
import type { Role, UserProfile } from "@/api/endpoints/auth.api";

function renderRoleGuard(allowedRoles: Role[]) {
  return render(
    <MemoryRouter initialEntries={["/admin/badges"]}>
      <Routes>
        <Route path="/login" element={<div>Login Page</div>} />
        <Route path="/unauthorized" element={<div>Unauthorized Page</div>} />
        <Route
          path="/admin/badges"
          element={
            <RoleGuard allowedRoles={allowedRoles}>
              <div>Admin Badges Content</div>
            </RoleGuard>
          }
        />
      </Routes>
    </MemoryRouter>
  );
}

describe("RoleGuard", () => {
  beforeEach(() => {
    localStorage.clear();
    useAuthStore.setState({
      user: null,
      accessToken: null,
      isAuthenticated: false,
      isLoading: false,
    });
  });

  it("redirects unauthenticated users to /login instead of /unauthorized", () => {
    renderRoleGuard(["ADMIN"]);
    expect(screen.getByText("Login Page")).toBeInTheDocument();
    expect(screen.queryByText("Unauthorized Page")).not.toBeInTheDocument();
  });

  it("waits with loading screen when authenticated but user profile is still loading", () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "token-123",
      user: null,
    });

    renderRoleGuard(["ADMIN"]);

    expect(screen.getByText("Đang tải thông tin người dùng...")).toBeInTheDocument();
    expect(screen.queryByText("Unauthorized Page")).not.toBeInTheDocument();
  });

  it("redirects to /unauthorized when user role is not allowed", () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "token-123",
      user: {
        id: "cand-1",
        email: "cand@rikkei.vn",
        fullName: "Candidate",
        role: "CANDIDATE",
      },
    });

    renderRoleGuard(["ADMIN", "STAFF"]);

    expect(screen.getByText("Unauthorized Page")).toBeInTheDocument();
  });

  it("allows access when user role matches allowedRoles (including ROLE_ prefix)", () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "token-123",
      user: {
        id: "admin-1",
        email: "admin@rikkei.vn",
        fullName: "Admin",
        role: "ROLE_ADMIN" as unknown as UserProfile["role"],
      },
    });

    renderRoleGuard(["ADMIN"]);

    expect(screen.getByText("Admin Badges Content")).toBeInTheDocument();
  });
});
