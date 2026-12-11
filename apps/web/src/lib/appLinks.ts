/**
 * Where the mobile app is downloaded.
 *
 * The app is not in the store yet, so this is a placeholder address. Once it
 * is published, set `VITE_APP_DOWNLOAD_URL` (or change the default here).
 */
export const APP_DOWNLOAD_URL: string =
  (import.meta.env.VITE_APP_DOWNLOAD_URL as string | undefined) ??
  'https://play.google.com/store/apps/details?id=cl.flashdrop.app';
