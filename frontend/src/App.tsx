import { useEffect, useState } from "react";
import { QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter } from "react-router-dom";
import { Toaster } from "sonner";
import { queryClient } from "./lib/queryClient";
import { AppRoutes } from "./routes/AppRoutes";
import { ErrorBoundary } from "./components/common/ErrorBoundary";
import { GlobalConfirmModal } from "./components/common/GlobalConfirmModal";
import { RouteLoadingFallback } from "./components/feedback/RouteLoadingFallback";
import { useAuthStore } from "./store/useAuthStore";

function shouldSkipInitialRefresh(): boolean {
  if (typeof window === "undefined") return true;
  if (window.location.pathname.startsWith("/evaluate/")) return true;
  const params = new URLSearchParams(window.location.search);
  return params.has("ticket") && params.get("auto") === "true";
}

export function App() {
  const [sessionBootstrapped, setSessionBootstrapped] = useState<boolean>(() =>
    shouldSkipInitialRefresh()
  );

  useEffect(() => {
    if (sessionBootstrapped) {
      return;
    }
    let active = true;
    void useAuthStore
      .getState()
      .bootstrapSession()
      .finally(() => {
        if (active) {
          setSessionBootstrapped(true);
        }
      });
    return () => {
      active = false;
    };
  }, [sessionBootstrapped]);

  return (
    <ErrorBoundary name="app-root">
      <QueryClientProvider client={queryClient}>
        <BrowserRouter>
          <ErrorBoundary name="routes">
            {sessionBootstrapped ? <AppRoutes /> : <RouteLoadingFallback />}
          </ErrorBoundary>
        </BrowserRouter>
        <GlobalConfirmModal />
        <Toaster
          position="top-right"
          richColors
          closeButton
          duration={3500}
          toastOptions={{
            className: "text-xs font-sans",
          }}
        />
      </QueryClientProvider>
    </ErrorBoundary>
  );
}

export default App;
