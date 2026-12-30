import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, RefreshCw, Save, Settings, Sliders } from "lucide-react";
import { toast } from "sonner";
import {
  adminSettingsApi,
  type SystemSettingItem,
} from "@/api/endpoints/adminSettings.api";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/common/Card";
import { Input } from "@/components/common/Input";
import { Skeleton } from "@/components/feedback/Skeleton";
import { shouldToastInCatch } from "@/utils/jobSafety";

export function AdminSettingsPage() {
  const queryClient = useQueryClient();
  const [draftValues, setDraftValues] = useState<Record<string, Record<string, unknown>>>({});
  const [reasons, setReasons] = useState<Record<string, string>>({});

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["adminSystemSettings"],
    queryFn: () => adminSettingsApi.listSettings(),
  });

  const updateMutation = useMutation({
    mutationFn: ({
      key,
      value,
      reason,
    }: {
      key: string;
      value: Record<string, unknown>;
      reason?: string;
    }) => adminSettingsApi.updateSetting(key, value, reason),
    onSuccess: (_, vars) => {
      toast.success(`Đã cập nhật cấu hình ${vars.key}`);
      setDraftValues((prev) => {
        const next = { ...prev };
        delete next[vars.key];
        return next;
      });
      queryClient.invalidateQueries({ queryKey: ["adminSystemSettings"] });
      setReasons((prev) => ({ ...prev, [vars.key]: "" }));
    },
    onError: (err: any) => {
      if (shouldToastInCatch(err)) {
        toast.error(err?.response?.data?.message || "Không thể cập nhật cấu hình");
      }
    },
  });

  const settings = data?.data ?? [];

  const getCurrentValue = (item: SystemSettingItem) => draftValues[item.key] ?? item.value;

  const setField = (item: SystemSettingItem, field: string, val: unknown) => {
    const base = getCurrentValue(item);
    setDraftValues((prev) => ({
      ...prev,
      [item.key]: { ...base, [field]: val },
    }));
  };

  return (
    <div className="space-y-4 pb-4">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <Settings className="h-5 w-5 text-primary shrink-0" />
            Cấu hình Tham số Vận hành
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Điều chỉnh hạn mức hệ thống, cờ tính năng (Feature Flags) và chế độ bảo trì trực tiếp trên giao diện.
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          leftIcon={<RefreshCw className="h-4 w-4" />}
          onClick={() => {
            setDraftValues({});
            refetch();
          }}
        >
          Làm mới
        </Button>
      </div>

      {isLoading ? (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {[1, 2, 3, 4].map((i) => (
            <Skeleton key={i} className="h-28 rounded-xl" />
          ))}
        </div>
      ) : isError ? (
        <div className="p-8 text-center text-sm text-danger">
          Không thể tải cấu hình hệ thống.
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 items-start">
          {settings.map((item) => {
            const val = getCurrentValue(item);
            const isMaintenance = item.key === "system.maintenance_mode";
            const isFeatureFlags = item.key === "feature.flags";

            return (
              <Card key={item.key} className={isMaintenance || isFeatureFlags ? "lg:col-span-2" : ""}>
                <CardHeader className="pb-2">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <CardTitle className="text-sm flex items-center gap-2">
                      {isMaintenance ? (
                        <AlertTriangle className="h-4 w-4 text-warning shrink-0" />
                      ) : (
                        <Sliders className="h-4 w-4 text-primary shrink-0" />
                      )}
                      <span className="font-mono">{item.key}</span>
                      <Badge variant="outline" size="sm">
                        {item.category}
                      </Badge>
                    </CardTitle>
                    <span className="text-xs text-muted">
                      Cập nhật: {new Date(item.updatedAt).toLocaleString("vi-VN")}
                    </span>
                  </div>
                  {item.description && (
                    <p className="text-xs text-muted mt-1">{item.description}</p>
                  )}
                </CardHeader>
                <CardContent className="space-y-3">
                  {isMaintenance ? (
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3 items-end">
                      <label className="flex items-center gap-2 text-sm text-foreground cursor-pointer">
                        <input
                          type="checkbox"
                          checked={Boolean(val.enabled)}
                          onChange={(e) => setField(item, "enabled", e.target.checked)}
                          className="h-4 w-4 accent-primary"
                        />
                        <span>Bật chế độ bảo trì toàn hệ thống (chỉ cho phép ADMIN truy cập)</span>
                      </label>
                      <Input
                        label="Thông báo bảo trì"
                        value={String(val.message ?? "")}
                        onChange={(e) => setField(item, "message", e.target.value)}
                      />
                    </div>
                  ) : isFeatureFlags ? (
                    <div className="flex flex-wrap gap-4">
                      {Object.entries(val).map(([flagKey, flagVal]) => (
                        <label
                          key={flagKey}
                          className="flex items-center gap-2 text-xs font-medium text-foreground cursor-pointer"
                        >
                          <input
                            type="checkbox"
                            checked={Boolean(flagVal)}
                            onChange={(e) => setField(item, flagKey, e.target.checked)}
                            className="h-4 w-4 accent-primary"
                          />
                          <span className="font-mono">{flagKey}</span>
                        </label>
                      ))}
                    </div>
                  ) : (
                    <div className="max-w-xs">
                      <Input
                        label="Giá trị số"
                        type="number"
                        value={String(val.value ?? "")}
                        onChange={(e) =>
                          setField(
                            item,
                            "value",
                            e.target.value === "" ? "" : Number(e.target.value)
                          )
                        }
                      />
                    </div>
                  )}

                  <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3 pt-2 border-t border-border">
                    <div className="flex-1 max-w-md">
                      <Input
                        label="Lý do thay đổi (ghi Audit Log)"
                        value={reasons[item.key] ?? ""}
                        onChange={(e) =>
                          setReasons((prev) => ({ ...prev, [item.key]: e.target.value }))
                        }
                        placeholder="VD: Tăng hạn mức AI cho đợt cao điểm..."
                      />
                    </div>
                    <Button
                      variant="primary"
                      size="sm"
                      leftIcon={<Save className="h-3.5 w-3.5" />}
                      isLoading={updateMutation.isPending && updateMutation.variables?.key === item.key}
                      onClick={() => {
                        if (!isMaintenance && !isFeatureFlags && (val.value === "" || Number.isNaN(Number(val.value)))) {
                          toast.error("Vui lòng nhập giá trị số hợp lệ");
                          return;
                        }
                        updateMutation.mutate({
                          key: item.key,
                          value: val,
                          reason: reasons[item.key],
                        });
                      }}
                    >
                      Lưu cấu hình
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
