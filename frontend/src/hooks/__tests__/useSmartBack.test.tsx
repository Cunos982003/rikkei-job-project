import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { markSessionHistoryBaseline, useSmartBack } from "@/hooks/useSmartBack";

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

function DetailWithSmartBack({ fallback }: { fallback: string }) {
  const handleBack = useSmartBack(fallback);
  const location = useLocation();
  return (
    <div>
      <span>Đang ở {location.pathname}</span>
      <button type="button" onClick={handleBack}>
        Quay lại
      </button>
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
});
