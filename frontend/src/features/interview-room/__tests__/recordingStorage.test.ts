import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  appendLiveChunk,
  clearLiveChunks,
  clearRecordingSegments,
  listLiveChunks,
  listRecordingSegments,
  saveRecordingSegment,
} from "@/features/interview-room/recordingStorage";

interface FakeRecord {
  key: string;
  scheduleId: string;
  [k: string]: unknown;
}

function createFakeIndexedDb(writeDelayMs = 15) {
  const stores = new Map<string, Map<string, FakeRecord>>();
  let openCalls = 0;

  const ensureStore = (name: string) => {
    let map = stores.get(name);
    if (!map) {
      map = new Map<string, FakeRecord>();
      stores.set(name, map);
    }
    return map;
  };

  const fakeDb = {
    objectStoreNames: {
      contains: (name: string) => stores.has(name),
    },
    createObjectStore: (name: string) => {
      ensureStore(name);
      return {
        createIndex: () => {},
      };
    },
    onclose: null as (() => void) | null,
    onversionchange: null as (() => void) | null,
    close: () => {
      fakeDb.onclose?.();
    },
    transaction: (storeName: string, _mode: IDBTransactionMode) => {
      const storeMap = ensureStore(storeName);
      const tx: {
        oncomplete: (() => void) | null;
        onerror: (() => void) | null;
        error: Error | null;
        objectStore: (name: string) => unknown;
      } = {
        oncomplete: null,
        onerror: null,
        error: null,
        objectStore: () => ({
          put: (item: FakeRecord) => {
            setTimeout(() => {
              storeMap.set(item.key, item);
              tx.oncomplete?.();
            }, writeDelayMs);
          },
          delete: (key: string) => {
            storeMap.delete(key);
          },
          index: () => ({
            getAll: (scheduleId: string) => {
              const req: { result: FakeRecord[]; onsuccess: (() => void) | null; onerror: (() => void) | null } = {
                result: [],
                onsuccess: null,
                onerror: null,
              };
              queueMicrotask(() => {
                req.result = Array.from(storeMap.values()).filter(
                  (item) => item.scheduleId === scheduleId
                );
                req.onsuccess?.();
                tx.oncomplete?.();
              });
              return req;
            },
            getAllKeys: (scheduleId: string) => {
              const req: { result: string[]; onsuccess: (() => void) | null; onerror: (() => void) | null } = {
                result: [],
                onsuccess: null,
                onerror: null,
              };
              queueMicrotask(() => {
                req.result = Array.from(storeMap.values())
                  .filter((item) => item.scheduleId === scheduleId)
                  .map((item) => item.key);
                req.onsuccess?.();
                setTimeout(() => {
                  tx.oncomplete?.();
                }, 0);
              });
              return req;
            },
          }),
        }),
      };
      return tx;
    },
  };

  const fakeIndexedDb = {
    open: () => {
      openCalls += 1;
      const req: {
        result: typeof fakeDb;
        error: Error | null;
        onupgradeneeded: (() => void) | null;
        onsuccess: (() => void) | null;
        onerror: (() => void) | null;
        onblocked: (() => void) | null;
      } = {
        result: fakeDb,
        error: null,
        onupgradeneeded: null,
        onsuccess: null,
        onerror: null,
        onblocked: null,
      };
      queueMicrotask(() => {
        req.onupgradeneeded?.();
        req.onsuccess?.();
      });
      return req;
    },
  };

  return {
    fakeIndexedDb,
    fakeDb,
    getOpenCalls: () => openCalls,
  };
}

describe("recordingStorage", () => {
  beforeEach(() => {
    const mock = createFakeIndexedDb(15);
    vi.stubGlobal("indexedDB", mock.fakeIndexedDb);
    (globalThis as Record<string, unknown>).__mockDb = mock;
  });

  afterEach(async () => {
    const mock = (globalThis as Record<string, unknown>).__mockDb as ReturnType<typeof createFakeIndexedDb>;
    mock?.fakeDb.close();
    delete (globalThis as Record<string, unknown>).__mockDb;
    vi.unstubAllGlobals();
  });

  it("serializes appendLiveChunk before clearLiveChunks so late chunks do not survive cleanup", async () => {
    const c0 = new Blob(["chunk-0"], { type: "video/webm" });
    const c1 = new Blob(["chunk-1"], { type: "video/webm" });

    // Fire slow live chunk writes without awaiting, then immediately clear
    void appendLiveChunk("sched-race", 0, c0);
    void appendLiveChunk("sched-race", 1, c1);
    await clearLiveChunks("sched-race");

    const remaining = await listLiveChunks("sched-race");
    expect(remaining).toHaveLength(0);
  });

  it("reuses a single IndexedDB connection across operations and sorts saved segments", async () => {
    const mock = (globalThis as Record<string, unknown>).__mockDb as ReturnType<typeof createFakeIndexedDb>;
    const b2 = new Blob(["seg-2"], { type: "video/webm" });
    const b0 = new Blob(["seg-0"], { type: "video/webm" });
    const b1 = new Blob(["seg-1"], { type: "video/webm" });

    await saveRecordingSegment("sched-sort", 2, b2);
    await saveRecordingSegment("sched-sort", 0, b0);
    await saveRecordingSegment("sched-sort", 1, b1);

    const segments = await listRecordingSegments("sched-sort");
    expect(segments.map((s) => s.segmentIndex)).toEqual([0, 1, 2]);
    expect(mock.getOpenCalls()).toBe(1);

    await clearRecordingSegments("sched-sort");
    expect(await listRecordingSegments("sched-sort")).toEqual([]);
  });
});
