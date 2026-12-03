import { Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/common/Button";
import { Input } from "@/components/common/Input";
import { createDefaultSlotDraft, type SlotDraft } from "./interviewCalendarUtils";

interface SlotDraftListEditorProps {
  slotDrafts: SlotDraft[];
  minDateTime: string;
  onChange: (updater: (prev: SlotDraft[]) => SlotDraft[]) => void;
}

export function SlotDraftListEditor({
  slotDrafts,
  minDateTime,
  onChange,
}: SlotDraftListEditorProps) {
  return (
    <div className="space-y-3">
      <div className="space-y-2.5">
        {slotDrafts.map((slot, index) => (
          <div
            key={index}
            className="p-3 rounded-xl border border-border bg-slate-50/70 grid grid-cols-1 sm:grid-cols-12 gap-3 items-end"
          >
            <div className="sm:col-span-5">
              <Input
                label={`Khung #${index + 1} — Bắt đầu *`}
                type="datetime-local"
                min={minDateTime}
                value={slot.startAt}
                onChange={(e) => {
                  const val = e.target.value;
                  onChange((prev) =>
                    prev.map((item, idx) =>
                      idx === index ? { ...item, startAt: val } : item
                    )
                  );
                }}
                required
              />
            </div>
            <div className="sm:col-span-5">
              <Input
                label="Kết thúc *"
                type="datetime-local"
                min={slot.startAt || minDateTime}
                value={slot.endAt}
                onChange={(e) => {
                  const val = e.target.value;
                  onChange((prev) =>
                    prev.map((item, idx) =>
                      idx === index ? { ...item, endAt: val } : item
                    )
                  );
                }}
                required
              />
            </div>
            <div className="sm:col-span-2 flex justify-end">
              <Button
                type="button"
                size="sm"
                variant="ghost"
                disabled={slotDrafts.length <= 1}
                onClick={() =>
                  onChange((prev) => prev.filter((_, idx) => idx !== index))
                }
                leftIcon={<Trash2 className="h-3.5 w-3.5 text-danger" />}
              >
                Xóa
              </Button>
            </div>
          </div>
        ))}
      </div>

      {slotDrafts.length < 5 && (
        <Button
          type="button"
          size="sm"
          variant="outline"
          leftIcon={<Plus className="h-3.5 w-3.5" />}
          onClick={() => onChange((prev) => [...prev, createDefaultSlotDraft()])}
        >
          Thêm khung giờ ({slotDrafts.length}/5)
        </Button>
      )}
    </div>
  );
}
