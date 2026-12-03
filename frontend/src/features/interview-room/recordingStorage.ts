const DB_NAME = "rikkei_meet_recordings";
const STORE_NAME = "segments";
const LIVE_STORE_NAME = "live_chunks";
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

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === "undefined") {
      reject(new Error("IndexedDB is not supported"));
      return;
    }
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, { keyPath: "key" });
        store.createIndex("by_schedule", "scheduleId", { unique: false });
      }
      if (!db.objectStoreNames.contains(LIVE_STORE_NAME)) {
        const liveStore = db.createObjectStore(LIVE_STORE_NAME, { keyPath: "key" });
        liveStore.createIndex("by_schedule", "scheduleId", { unique: false });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function saveRecordingSegment(
  scheduleId: string,
  segmentIndex: number,
  blob: Blob
): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, "readwrite");
      const store = tx.objectStore(STORE_NAME);
      const item: StoredRecordingSegment = {
        key: `${scheduleId}:${segmentIndex}`,
        scheduleId,
        segmentIndex,
        blob,
        createdAt: Date.now(),
      };
      store.put(item);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Fallback gracefully if IndexedDB is unavailable
  }
}

export async function listRecordingSegments(
  scheduleId: string
): Promise<StoredRecordingSegment[]> {
  try {
    const db = await openDb();
    const items = await new Promise<StoredRecordingSegment[]>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, "readonly");
      const store = tx.objectStore(STORE_NAME);
      const index = store.index("by_schedule");
      const req = index.getAll(scheduleId);
      req.onsuccess = () => resolve((req.result as StoredRecordingSegment[]) || []);
      req.onerror = () => reject(req.error);
    });
    db.close();
    return items.sort((a, b) => a.segmentIndex - b.segmentIndex);
  } catch {
    return [];
  }
}

export async function clearRecordingSegments(scheduleId: string): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, "readwrite");
      const store = tx.objectStore(STORE_NAME);
      const index = store.index("by_schedule");
      const req = index.getAllKeys(scheduleId);
      req.onsuccess = () => {
        for (const key of req.result) {
          store.delete(key);
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Ignore cleanup errors
  }
}

export async function appendLiveChunk(
  scheduleId: string,
  chunkIndex: number,
  blob: Blob
): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(LIVE_STORE_NAME, "readwrite");
      const store = tx.objectStore(LIVE_STORE_NAME);
      const item: StoredLiveChunk = {
        key: `${scheduleId}:${chunkIndex}`,
        scheduleId,
        chunkIndex,
        blob,
        createdAt: Date.now(),
      };
      store.put(item);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Ignore IndexedDB errors during live chunk backup
  }
}

export async function listLiveChunks(scheduleId: string): Promise<Blob[]> {
  try {
    const db = await openDb();
    const items = await new Promise<StoredLiveChunk[]>((resolve, reject) => {
      const tx = db.transaction(LIVE_STORE_NAME, "readonly");
      const store = tx.objectStore(LIVE_STORE_NAME);
      const index = store.index("by_schedule");
      const req = index.getAll(scheduleId);
      req.onsuccess = () => resolve((req.result as StoredLiveChunk[]) || []);
      req.onerror = () => reject(req.error);
    });
    db.close();
    return items
      .sort((a, b) => a.chunkIndex - b.chunkIndex)
      .map((item) => item.blob);
  } catch {
    return [];
  }
}

export async function clearLiveChunks(scheduleId: string): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(LIVE_STORE_NAME, "readwrite");
      const store = tx.objectStore(LIVE_STORE_NAME);
      const index = store.index("by_schedule");
      const req = index.getAllKeys(scheduleId);
      req.onsuccess = () => {
        for (const key of req.result) {
          store.delete(key);
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Ignore cleanup errors
  }
}
