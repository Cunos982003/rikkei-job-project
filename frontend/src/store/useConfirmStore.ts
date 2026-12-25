import { create } from "zustand";

export interface ConfirmOptions {
  title?: string;
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  variant?: "primary" | "danger";
}

interface ConfirmState {
  isOpen: boolean;
  options: ConfirmOptions | null;
  resolve: ((confirmed: boolean) => void) | null;
  open: (options: ConfirmOptions) => Promise<boolean>;
  close: (confirmed: boolean) => void;
}

export const useConfirmStore = create<ConfirmState>((set, get) => ({
  isOpen: false,
  options: null,
  resolve: null,
  open: (options) =>
    new Promise<boolean>((resolve) => {
      const prevResolve = get().resolve;
      if (prevResolve) {
        prevResolve(false);
      }
      set({ isOpen: true, options, resolve });
    }),
  close: (confirmed) => {
    const resolver = get().resolve;
    set({ isOpen: false, options: null, resolve: null });
    resolver?.(confirmed);
  },
}));

/**
 * Mở hộp thoại xác nhận chuẩn hệ thống (thay thế window.confirm).
 */
export function confirmAction(options: ConfirmOptions | string): Promise<boolean> {
  const normalized: ConfirmOptions =
    typeof options === "string" ? { message: options } : options;
  return useConfirmStore.getState().open(normalized);
}
