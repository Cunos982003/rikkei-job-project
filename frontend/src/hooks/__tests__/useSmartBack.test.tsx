import { useEffect } from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Outlet, Route, Routes, useLocation, useNavigate, useNavigationType } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { markSessionHistoryBaseline, recordSessionRoute, useSmartBack } from "@/hooks/useSmartBack";

function TrailWrapper() {
  const location = useLocation();
  const navType = useNavigationType();
  useEffect(() => {
    recordSessionRoute(`${location.pathname}${location.search}`, navType);
  }, [location.pathname, location.search, navType]);
  return <Outlet />;
}

function PreviousPage({ target }: { target: string }) {
  const navigate = useNavigate();
  return (
    <div>
      <span>Trang trước đó</span>
      <button type="button" onClick={() => navigate(target)}>
        Đi tới chi tiết
      </button>
    </div>
  );
}

function DetailWithSmartBack({
  fallback,
  excludeSuffixes,
  nextTarget,
  nextLabel,
}: {
  fallback: string;
  excludeSuffixes?: string[];
  nextTarget?: string;
  nextLabel?: string;
}) {
  const handleBack = useSmartBack(fallback, excludeSuffixes ? { excludeSuffixes } : undefined);
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <div>
      <span>Đang ở {location.pathname}</span>
      <button type="button" onClick={handleBack}>
        Quay lại
      </button>
      {nextTarget && (
        <button type="button" onClick={() => navigate(nextTarget)}>
          {nextLabel || "Tiếp tục"}
        </button>
      )}
    </div>
  );
}

describe("useSmartBack", () => {
  beforeEach(() => {
    window.history.replaceState({ idx: 0 }, "", "/");
    markSessionHistoryBaseline();
  });

  afterEach(() => {
    window.history.replaceState({ idx: 0 }, "", "/");
    markSessionHistoryBaseline();
  });

  it("navigates back (-1) to the exact previous page when current history idx is above session baseline", () => {
    render(
      <MemoryRouter initialEntries={["/hr/internal-proposals"]}>
        <Routes>
          <Route path="/hr/internal-proposals" element={<PreviousPage target="/hr/jobs/123" />} />
          <Route path="/hr/jobs/123" element={<DetailWithSmartBack fallback="/hr/jobs" />} />
          <Route path="/hr/jobs" element={<div>Danh sách cố định</div>} />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole("button", { name: "Đi tới chi tiết" }));
    expect(screen.getByText("Đang ở /hr/jobs/123")).toBeInTheDocument();

    // Giả lập history idx tăng sau điều hướng trong trình duyệt
    window.history.replaceState({ idx: 1 }, "", "/hr/jobs/123");
    fireEvent.click(screen.getByRole("button", { name: "Quay lại" }));

    expect(screen.getByText("Trang trước đó")).toBeInTheDocument();
  });

  it("falls back to fallbackPath when opened directly without prior history in the current session", () => {
    window.history.replaceState({ idx: 3 }, "", "/staff/jobs/999");
    markSessionHistoryBaseline();

    render(
      <MemoryRouter initialEntries={["/staff/jobs/999"]}>
        <Routes>
          <Route path="/staff/jobs/999" element={<DetailWithSmartBack fallback="/staff/jobs" />} />
          <Route path="/staff/jobs" element={<div>Trang fallback Staff Jobs</div>} />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole("button", { name: "Quay lại" }));
    expect(screen.getByText("Trang fallback Staff Jobs")).toBeInTheDocument();
  });

  it("returns to /hr/ioc from /hr/jobs/:id via session route trail even if window.history.state.idx is reset or 0", () => {
    window.history.replaceState({}, "", "/hr/ioc");

    render(
      <MemoryRouter initialEntries={["/hr/ioc"]}>
        <Routes>
          <Route element={<TrailWrapper />}>
            <Route path="/hr/ioc" element={<PreviousPage target="/hr/jobs/job-ioc-1" />} />
            <Route path="/hr/jobs/:id" element={<DetailWithSmartBack fallback="/hr/jobs" />} />
            <Route path="/hr/jobs" element={<div>Danh sách tin tuyển dụng</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole("button", { name: "Đi tới chi tiết" }));
    expect(screen.getByText("Đang ở /hr/jobs/job-ioc-1")).toBeInTheDocument();

    // Giả lập trường hợp history.state.idx bị reset về 0
    window.history.replaceState({ idx: 0 }, "", "/hr/jobs/job-ioc-1");
    fireEvent.click(screen.getByRole("button", { name: "Quay lại" }));

    expect(screen.getByText("Trang trước đó")).toBeInTheDocument();
    expect(screen.queryByText("Danh sách tin tuyển dụng")).not.toBeInTheDocument();
  });

  it("never loops between detail and /edit when detail excludes /edit and /board", () => {
    window.history.replaceState({}, "", "/hr/jobs");

    render(
      <MemoryRouter initialEntries={["/hr/jobs"]}>
        <Routes>
          <Route element={<TrailWrapper />}>
            <Route path="/hr/jobs" element={<PreviousPage target="/hr/jobs/1" />} />
            <Route
              path="/hr/jobs/:id"
              element={
                <DetailWithSmartBack
                  fallback="/hr/jobs"
                  excludeSuffixes={["/edit", "/board"]}
                  nextTarget="/hr/jobs/1/edit"
                  nextLabel="Sửa tin"
                />
              }
            />
            <Route
              path="/hr/jobs/:id/edit"
              element={
                <DetailWithSmartBack
                  fallback="/hr/jobs"
                  nextTarget="/hr/jobs/1"
                  nextLabel="Xem chi tiết"
                />
              }
            />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole("button", { name: "Đi tới chi tiết" }));
    expect(screen.getByText("Đang ở /hr/jobs/1")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Sửa tin" }));
    expect(screen.getByText("Đang ở /hr/jobs/1/edit")).toBeInTheDocument();

    // Điều hướng lại sang detail rồi bấm Quay lại trên detail -> phải nhảy về /hr/jobs chứ không quay ngược vào /edit
    fireEvent.click(screen.getByRole("button", { name: "Xem chi tiết" }));
    expect(screen.getByText("Đang ở /hr/jobs/1")).toBeInTheDocument();

    window.history.replaceState({ idx: 0 }, "", "/hr/jobs/1");
    fireEvent.click(screen.getByRole("button", { name: "Quay lại" }));
    expect(screen.getByText("Trang trước đó")).toBeInTheDocument();
  });
});
