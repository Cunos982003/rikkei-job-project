import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LoginPage } from "@/pages/auth/LoginPage";
import { useAuthStore } from "@/store/useAuthStore";
import type { Role } from "@/api/endpoints/auth.api";

describe("LoginPage default initial landing page per role", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each<{ role: Role; expectedText: string }>([
    { role: "CANDIDATE", expectedText: "LANDED_CANDIDATE_JOBS" },
    { role: "HR", expectedText: "LANDED_HR_JOBS" },
    { role: "STAFF", expectedText: "LANDED_STAFF_REPORTS" },
    { role: "MENTOR", expectedText: "LANDED_MENTOR_STUDENTS" },
    { role: "ADMIN", expectedText: "LANDED_ADMIN_DASHBOARD" },
  ])("always redirects $role to its configured default page even if state.from is present", async ({ role, expectedText }) => {
    const loginSpy = vi.fn().mockResolvedValue({
      accessToken: "token",
      refreshToken: "refresh",
      user: {
        id: "user-1",
        email: "user@rikkei.test",
        fullName: "Test User",
        role,
      },
    });
    useAuthStore.setState({ login: loginSpy });

    render(
      <MemoryRouter
        initialEntries={[
          {
            pathname: "/login",
            state: { from: { pathname: `/${role.toLowerCase()}/some-old-page` } },
          },
        ]}
      >
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/candidate/jobs" element={<div>LANDED_CANDIDATE_JOBS</div>} />
          <Route path="/hr/jobs" element={<div>LANDED_HR_JOBS</div>} />
          <Route path="/staff/reports" element={<div>LANDED_STAFF_REPORTS</div>} />
          <Route path="/mentor/students" element={<div>LANDED_MENTOR_STUDENTS</div>} />
          <Route path="/admin/dashboard" element={<div>LANDED_ADMIN_DASHBOARD</div>} />
        </Routes>
      </MemoryRouter>
    );

    // Chuyển sang tab mật khẩu (Doanh nghiệp & HR)
    fireEvent.click(screen.getByRole("button", { name: /Doanh nghiệp & HR/i }));

    fireEvent.change(screen.getByPlaceholderText(/hr1@rikkeijobs\.test/i), {
      target: { value: "user@rikkei.test" },
    });
    fireEvent.change(screen.getByPlaceholderText(/Nhập mật khẩu của bạn/i), {
      target: { value: "Secret123!" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Đăng nhập bằng Mật khẩu/i }));

    await waitFor(() => {
      expect(loginSpy).toHaveBeenCalledTimes(1);
    });
    await waitFor(() => {
      expect(screen.getByText(expectedText)).toBeInTheDocument();
    });
  });

  it("also redirects SSO login straight to role default page ignoring state.from", async () => {
    const ssoSpy = vi.fn().mockResolvedValue({
      accessToken: "token",
      refreshToken: "refresh",
      user: {
        id: "cand-1",
        email: "cand@rikkei.test",
        fullName: "Ứng viên SSO",
        role: "CANDIDATE",
      },
    });
    useAuthStore.setState({ ssoLogin: ssoSpy });

    render(
      <MemoryRouter
        initialEntries={[
          {
            pathname: "/login",
            state: { from: { pathname: "/candidate/profile" } },
          },
        ]}
      >
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/candidate/jobs" element={<div>LANDED_CANDIDATE_JOBS</div>} />
          <Route path="/candidate/profile" element={<div>OLD_PROFILE_PAGE</div>} />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.change(screen.getByPlaceholderText(/TICKET-STD-001/i), {
      target: { value: "TICKET-TEST-999" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Xác thực & Đăng nhập SSO/i }));

    await waitFor(() => {
      expect(ssoSpy).toHaveBeenCalledWith("TICKET-TEST-999");
    });
    await waitFor(() => {
      expect(screen.getByText("LANDED_CANDIDATE_JOBS")).toBeInTheDocument();
    });
  });

  it("never sends hardcoded X-Service-Key from client JS when requesting a mock SSO ticket", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch").mockResolvedValue({
      json: async () => ({ ticket: "TICKET-MOCK-123" }),
    } as Response);

    render(
      <MemoryRouter initialEntries={["/login"]}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
        </Routes>
      </MemoryRouter>
    );

    const mockBtn = screen.getByRole("button", { name: /Lấy vé mẫu nhanh/i });
    fireEvent.click(mockBtn);

    await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(1));
    const init = fetchSpy.mock.calls[0]?.[1] as RequestInit | undefined;
    const headers = (init?.headers ?? {}) as Record<string, string>;
    expect(headers["X-Service-Key"]).toBeUndefined();
    expect(headers["x-service-key"]).toBeUndefined();
  });
});
