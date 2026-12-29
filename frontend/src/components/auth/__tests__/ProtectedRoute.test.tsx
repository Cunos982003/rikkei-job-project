import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ProtectedRoute } from "@/components/auth/ProtectedRoute";
import { useAuthStore } from "@/store/useAuthStore";
import type { UserProfile } from "@/api/endpoints/auth.api";

const sampleUser: UserProfile = {
  id: "user-1",
  email: "admin@rikkei.vn",
  fullName: "Admin User",
  role: "ADMIN",
};

function LoginPageSpy() {
  const loc = useLocation();
  const fromPath = (loc.state as { from?: { pathname?: string } } | null)?.from?.pathname || "none";
  return (
    <div>
      <span>Login Page</span>
      <span data-testid="login-spy">{fromPath}</span>
    </div>
  );
}

function renderWithRouter(initialEntry = "/admin/skills") {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[initialEntry]}>
      <Routes>
        <Route path="/login" element={<LoginPageSpy />} />
        <Route
          path="/admin/skills"
          element={
            <ProtectedRoute>
              <div>Protected Content</div>
            </ProtectedRoute>
          }
        />
      </Routes>
    </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("ProtectedRoute", () => {
  const originalFetchMe = useAuthStore.getState().fetchMe;
  const originalLogout = useAuthStore.getState().logout;

  beforeEach(() => {
    localStorage.clear();
    useAuthStore.setState({
      user: null,
      accessToken: null,
      isAuthenticated: false,
      isLoading: false,
      skipNextRedirectFrom: false,
      fetchMe: originalFetchMe,
      logout: originalLogout,
    });
  });

  it("redirects unauthenticated users to /login with from state for deep links", () => {
    renderWithRouter("/admin/skills");
    expect(screen.getByTestId("login-spy")).toHaveTextContent("/admin/skills");
  });

  it("redirects to /login WITHOUT from state after explicit logout", () => {
    useAuthStore.setState({
      isAuthenticated: false,
      skipNextRedirectFrom: true,
    });
    renderWithRouter("/admin/skills");
    expect(screen.getByTestId("login-spy")).toHaveTextContent("none");
  });

  it("renders loading indicator while auth store is loading", () => {
    useAuthStore.setState({ isLoading: true });
    renderWithRouter();
    expect(screen.getByText("Đang kiểm tra quyền truy cập...")).toBeInTheDocument();
  });

  it("calls logout immediately when authenticated flag is set without any token", async () => {
    const fetchMeMock = vi.fn().mockResolvedValue(undefined);
    const logoutMock = vi.fn(() => {
      useAuthStore.setState({ isAuthenticated: false, user: null, accessToken: null });
    });
    useAuthStore.setState({
      isAuthenticated: true,
      user: null,
      accessToken: null,
      fetchMe: fetchMeMock,
      logout: logoutMock,
    });

    renderWithRouter();

    await waitFor(() => {
      expect(logoutMock).toHaveBeenCalledTimes(1);
    });
    expect(fetchMeMock).not.toHaveBeenCalled();
    expect(await screen.findByText("Login Page")).toBeInTheDocument();
  });

  it("calls fetchMe when token exists without user and logs out if fetchMe leaves user empty", async () => {
    const fetchMeMock = vi.fn().mockResolvedValue(undefined);
    const logoutMock = vi.fn(() => {
      useAuthStore.setState({ isAuthenticated: false, user: null, accessToken: null });
    });
    useAuthStore.setState({
      isAuthenticated: true,
      user: null,
      accessToken: "jwt-token-123",
      fetchMe: fetchMeMock,
      logout: logoutMock,
    });

    renderWithRouter();

    await waitFor(() => {
      expect(fetchMeMock).toHaveBeenCalledTimes(1);
      expect(logoutMock).toHaveBeenCalledTimes(1);
    });
    expect(await screen.findByText("Login Page")).toBeInTheDocument();
  });

  it("renders protected children when authenticated and user is present", () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "jwt-token-123",
      user: sampleUser,
    });

    renderWithRouter();

    expect(screen.getByText("Protected Content")).toBeInTheDocument();
  });

  it("blocks protected children and shows ForceChangePasswordModal when mustChangePassword is true", () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "jwt-token-123",
      user: { ...sampleUser, mustChangePassword: true },
    });

    renderWithRouter();

    expect(screen.getByText("Thiết lập mật khẩu lần đầu")).toBeInTheDocument();
    expect(screen.queryByText("Protected Content")).not.toBeInTheDocument();
  });
});
