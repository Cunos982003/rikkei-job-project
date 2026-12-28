const DB_NAME = "rikkei_meet_recordings";
const STORE_NAME = "segments";
const LIVE_STORE_NAME = "live_chunks";
const SCHEDULE_INDEX = "by_schedule";
const DB_VERSION = 2;

export interface StoredRecordingSegment {
  key: string;
  scheduleId: string;
  segmentIndex: number;
  blob: Blob;
  createdAt: number;
}

export interface StoredLiveChunk {
  key: string;
  scheduleId: string;
  chunkIndex: number;
  blob: Blob;
  createdAt: number;
}

let dbPromise: Promise<IDBDatabase> | null = null;
const scheduleQueues = new Map<string, Promise<unknown>>();

function getDb(): Promise<IDBDatabase> {
  if (dbPromise) {
    return dbPromise;
  }

  dbPromise = new Promise<IDBDatabase>((resolve, reject) => {
    if (typeof indexedDB === "undefined") {
      dbPromise = null;
      reject(new Error("IndexedDB is not supported"));
      return;
    }

    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, { keyPath: "key" });
        store.createIndex(SCHEDULE_INDEX, "scheduleId", { unique: false });
      }
      if (!db.objectStoreNames.contains(LIVE_STORE_NAME)) {
        const liveStore = db.createObjectStore(LIVE_STORE_NAME, { keyPath: "key" });
        liveStore.createIndex(SCHEDULE_INDEX, "scheduleId", { unique: false });
      }
    };
    req.onsuccess = () => {
      const db = req.result;
      db.onclose = () => {
        dbPromise = null;
      };
      db.onversionchange = () => {
        db.close();
        dbPromise = null;
      };
      resolve(db);
    };
    req.onerror = () => {
      dbPromise = null;
      reject(req.error);
    };
    req.onblocked = () => {
      dbPromise = null;
      reject(new Error("IndexedDB connection is blocked"));
    };
  });

  return dbPromise;
}

async function runWithDb<T>(operation: (db: IDBDatabase) => Promise<T>): Promise<T> {
  const db = await getDb();
  try {
    return await operation(db);
  } catch (err) {
    if (err instanceof DOMException && err.name === "InvalidStateError") {
      dbPromise = null;
      const freshDb = await getDb();
      return operation(freshDb);
    }
    throw err;
  }
}

function enqueueForSchedule<T>(scheduleId: string, task: () => Promise<T>): Promise<T> {
  const previous = scheduleQueues.get(scheduleId) ?? Promise.resolve();
  const next = previous.catch(() => undefined).then(task);
  scheduleQueues.set(scheduleId, next);
  void next.finally(() => {
    if (scheduleQueues.get(scheduleId) === next) {
      scheduleQueues.delete(scheduleId);
    }
  });
  return next;
}

function putBySchedule(
  storeName: string,
  item: StoredRecordingSegment | StoredLiveChunk
): Promise<void> {
  return enqueueForSchedule(item.scheduleId, async () => {
    try {
      await runWithDb(
        (db) =>
          new Promise<void>((resolve, reject) => {
            const tx = db.transaction(storeName, "readwrite");
            tx.objectStore(storeName).put(item);
            tx.oncomplete = () => resolve();
            tx.onerror = () => reject(tx.error);
          })
      );
    } catch {
      // Fallback gracefully if IndexedDB is unavailable
    }
  });
}

function listBySchedule<T>(storeName: string, scheduleId: string): Promise<T[]> {
  return enqueueForSchedule(scheduleId, async () => {
    try {
      return await runWithDb(
        (db) =>
          new Promise<T[]>((resolve, reject) => {
            const tx = db.transaction(storeName, "readonly");
            const index = tx.objectStore(storeName).index(SCHEDULE_INDEX);
            const req = index.getAll(scheduleId);
            req.onsuccess = () => resolve((req.result as T[]) || []);
            req.onerror = () => reject(req.error);
          })
      );
    } catch {
      return [];
    }
  });
}

function clearBySchedule(storeName: string, scheduleId: string): Promise<void> {
  return enqueueForSchedule(scheduleId, async () => {
    try {
      await runWithDb(
        (db) =>
          new Promise<void>((resolve, reject) => {
            const tx = db.transaction(storeName, "readwrite");
            const store = tx.objectStore(storeName);
            const req = store.index(SCHEDULE_INDEX).getAllKeys(scheduleId);
            req.onsuccess = () => {
              for (const key of req.result) {
                store.delete(key);
              }
            };
            tx.oncomplete = () => resolve();
            tx.onerror = () => reject(tx.error);
          })
      );
    } catch {
      // Ignore cleanup errors
    }
  });
}

export function saveRecordingSegment(
  scheduleId: string,
  segmentIndex: number,
  blob: Blob
): Promise<void> {
  return putBySchedule(STORE_NAME, {
    key: `${scheduleId}:${segmentIndex}`,
    scheduleId,
    segmentIndex,
    blob,
    createdAt: Date.now(),
  });
}

export async function listRecordingSegments(
  scheduleId: string
): Promise<StoredRecordingSegment[]> {
  const items = await listBySchedule<StoredRecordingSegment>(STORE_NAME, scheduleId);
  return items.sort((a, b) => a.segmentIndex - b.segmentIndex);
}

export function clearRecordingSegments(scheduleId: string): Promise<void> {
  return clearBySchedule(STORE_NAME, scheduleId);
}

export function appendLiveChunk(
  scheduleId: string,
  chunkIndex: number,
  blob: Blob
): Promise<void> {
  return putBySchedule(LIVE_STORE_NAME, {
    key: `${scheduleId}:${chunkIndex}`,
    scheduleId,
    chunkIndex,
    blob,
    createdAt: Date.now(),
  });
}

export async function listLiveChunks(scheduleId: string): Promise<Blob[]> {
  const items = await listBySchedule<StoredLiveChunk>(LIVE_STORE_NAME, scheduleId);
  return items
    .sort((a, b) => a.chunkIndex - b.chunkIndex)
    .map((item) => item.blob);
}

export function clearLiveChunks(scheduleId: string): Promise<void> {
  return clearBySchedule(LIVE_STORE_NAME, scheduleId);
}

const FAILED_SEGMENTS_KEY_PREFIX = "rikkei_failed_segments_";

function failedSegmentsKey(scheduleId: string): string {
  return `${FAILED_SEGMENTS_KEY_PREFIX}${scheduleId}`;
}

export function getFailedSegmentIndices(scheduleId: string): Set<number> {
  try {
    const raw = localStorage.getItem(failedSegmentsKey(scheduleId));
    if (!raw) return new Set();
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return new Set();
    return new Set(
      parsed.filter(
        (n): n is number => typeof n === "number" && Number.isInteger(n) && n >= 0
      )
    );
  } catch {
    return new Set();
  }
}

function persistFailedSegmentIndices(scheduleId: string, indices: Set<number>): void {
  try {
    if (indices.size === 0) {
      localStorage.removeItem(failedSegmentsKey(scheduleId));
      return;
    }
    localStorage.setItem(
      failedSegmentsKey(scheduleId),
      JSON.stringify(Array.from(indices).sort((a, b) => a - b))
    );
  } catch {
    // Ignore localStorage quota/access errors
  }
}

export function markSegmentUploadFailed(scheduleId: string, segmentIndex: number): void {
  const indices = getFailedSegmentIndices(scheduleId);
  indices.add(segmentIndex);
  persistFailedSegmentIndices(scheduleId, indices);
}

export function clearSegmentUploadFailed(scheduleId: string, segmentIndex: number): void {
  const indices = getFailedSegmentIndices(scheduleId);
  if (indices.delete(segmentIndex)) {
    persistFailedSegmentIndices(scheduleId, indices);
  }
}

export function clearAllFailedSegments(scheduleId: string): void {
  try {
    localStorage.removeItem(failedSegmentsKey(scheduleId));
  } catch {
    // Ignore localStorage errors
  }
}
