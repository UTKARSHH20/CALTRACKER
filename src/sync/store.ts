import type { SyncState } from './types';
import { SyncEngine } from './engine';

/**
 * Where the engine's state lives between launches: records, the outbox of unpushed changes, and
 * the pull cursor. A device with sync switched off never creates one of these.
 */
export interface SyncStore {
  load(): Promise<SyncState | null>;
  save(state: SyncState): Promise<void>;
  clear(): Promise<void>;
}

/** For tests, and for a device that has sync configured but no storage to write to yet. */
export class MemorySyncStore implements SyncStore {
  private state: SyncState | null = null;

  async load(): Promise<SyncState | null> {
    return this.state ? (JSON.parse(JSON.stringify(this.state)) as SyncState) : null;
  }

  async save(state: SyncState): Promise<void> {
    this.state = JSON.parse(JSON.stringify(state)) as SyncState;
  }

  async clear(): Promise<void> {
    this.state = null;
  }
}

/**
 * The durable store the web app would use. It keeps sync state in its own IndexedDB database, so
 * the existing `openmycaltracker_db` (and the backup format that reads it) is untouched.
 */
export class IndexedDbSyncStore implements SyncStore {
  private static readonly DB_NAME = 'openmycaltracker_sync';
  private static readonly STORE = 'engine';
  private static readonly KEY = 'state';

  private open(): Promise<IDBDatabase> {
    return new Promise((resolve, reject) => {
      const req = indexedDB.open(IndexedDbSyncStore.DB_NAME, 1);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(IndexedDbSyncStore.STORE)) {
          db.createObjectStore(IndexedDbSyncStore.STORE);
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  async load(): Promise<SyncState | null> {
    const db = await this.open();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(IndexedDbSyncStore.STORE, 'readonly');
      const req = tx.objectStore(IndexedDbSyncStore.STORE).get(IndexedDbSyncStore.KEY);
      req.onsuccess = () => resolve((req.result as SyncState | undefined) ?? null);
      req.onerror = () => reject(req.error);
    });
  }

  async save(state: SyncState): Promise<void> {
    const db = await this.open();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(IndexedDbSyncStore.STORE, 'readwrite');
      tx.objectStore(IndexedDbSyncStore.STORE).put(state, IndexedDbSyncStore.KEY);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async clear(): Promise<void> {
    const db = await this.open();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(IndexedDbSyncStore.STORE, 'readwrite');
      tx.objectStore(IndexedDbSyncStore.STORE).delete(IndexedDbSyncStore.KEY);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }
}

/** Load a device's engine from its store, or start a fresh one and save it. */
export async function restoreEngine(store: SyncStore, deviceId: string): Promise<SyncEngine> {
  const state = await store.load();
  if (state) {
    if (state.deviceId !== deviceId) {
      throw new Error(`sync store belongs to ${state.deviceId}, not ${deviceId}`);
    }
    return SyncEngine.fromJSON(state);
  }
  const engine = SyncEngine.create(deviceId);
  await store.save(engine.toJSON());
  return engine;
}
