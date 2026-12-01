import { AlertCircle, X, Check } from "lucide-react";
import { Button } from "./Button";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "./Card";

interface ConfirmDialogProps {
  isOpen: boolean;
  onClose: () => void;
  onConfirm: () => void;
  title: string;
  description: string;
  confirmText?: string;
  cancelText?: string;
  variant?: "danger" | "primary" | "secondary";
  isLoading?: boolean;
}

export function ConfirmDialog({
  isOpen,
  onClose,
  onConfirm,
  title,
  description,
  confirmText = "Xác nhận",
  cancelText = "Hủy",
  variant = "danger",
  isLoading = false,
}: ConfirmDialogProps) {
  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50">
      <Card className="w-full max-w-md">
        <CardHeader>
          <div className="flex items-center gap-3">
            <div className={`p-3 rounded-full ${
              variant === "danger" ? "bg-rose-100 text-rose-600" :
              variant === "primary" ? "bg-primary/10 text-primary" :
              "bg-slate-100 text-slate-600"
            }`}>
              <AlertCircle className="h-6 w-6" />
            </div>
            <CardTitle className="text-lg">{title}</CardTitle>
          </div>
          <CardDescription className="text-base">{description}</CardDescription>
        </CardHeader>
        <CardContent className="flex justify-end gap-3 pt-4">
          <Button
            variant="outline"
            onClick={onClose}
            disabled={isLoading}
            leftIcon={<X className="h-4 w-4" />}
          >
            {cancelText}
          </Button>
          <Button
            variant={variant === "danger" ? "danger" : variant}
            onClick={onConfirm}
            isLoading={isLoading}
            leftIcon={<Check className="h-4 w-4" />}
          >
            {confirmText}
          </Button>
        </CardContent>
      </Card>
    </div>
  );
}