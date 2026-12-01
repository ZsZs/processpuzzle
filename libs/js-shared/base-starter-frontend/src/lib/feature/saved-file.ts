import { InjectionToken } from '@angular/core';

/** Hands a generated file to the browser as a download. */
export function saveFile(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
}

/** How a file is handed to the user, replaceable so that a test need not trigger a real download. */
export const SAVE_FILE = new InjectionToken<(blob: Blob, fileName: string) => void>('SAVE_FILE', { providedIn: 'root', factory: () => saveFile });
