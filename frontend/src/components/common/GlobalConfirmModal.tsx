import { Modal } from "./Modal";
import { Button } from "./Button";
import { useConfirmStore } from "../../store/useConfirmStore";

export function GlobalConfirmModal() {
  const { isOpen, options, close } = useConfirmStore();

  return (
    <Modal
      isOpen={isOpen}
      onClose={() => close(false)}
      title={options?.title || "Xác nhận thao tác"}
      size="sm"
      footer={
        <>
          <Button type="button" variant="outline" size="sm" onClick={() => close(false)}>
            {options?.cancelLabel || "Hủy"}
          </Button>
          <Button
            type="button"
            variant={options?.variant === "danger" ? "danger" : "primary"}
            size="sm"
            onClick={() => close(true)}
          >
            {options?.confirmLabel || "Xác nhận"}
          </Button>
        </>
      }
    >
      <p className="text-sm text-foreground leading-relaxed">{options?.message}</p>
    </Modal>
  );
}
