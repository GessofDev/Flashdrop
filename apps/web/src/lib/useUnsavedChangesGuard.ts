import { useEffect } from 'react';

/** Question asked before leaving a form with changes that were not saved. */
export const UNSAVED_CHANGES_MESSAGE = 'Tienes cambios sin guardar. ¿Salir igual?';

/**
 * Ask before leaving a screen with changes that were not saved.
 *
 * The store changed its hours, left the screen and the change was lost
 * without a word (QA de casos de borde, X04). While `dirty`:
 *
 * - closing or reloading the tab triggers the question of the browser;
 * - a click on a link of the app asks first, and staying cancels it.
 *
 * The app uses `BrowserRouter`, where the blocker of React Router is not
 * available, so the links are guarded at the document before the router
 * reads the click.
 */
export function useUnsavedChangesGuard(dirty: boolean): void {
  useEffect(() => {
    if (!dirty) {
      return undefined;
    }

    const onBeforeUnload = (event: BeforeUnloadEvent): void => {
      event.preventDefault();
      // Older browsers need a value to show their own question.
      event.returnValue = '';
    };

    const onClick = (event: MouseEvent): void => {
      // With a modifier the link opens elsewhere and this screen stays.
      const elsewhere = event.metaKey || event.ctrlKey || event.shiftKey || event.altKey;

      if (event.defaultPrevented || event.button !== 0 || elsewhere) {
        return;
      }

      const target = event.target instanceof Element ? event.target : null;
      const link = target?.closest('a[href]');

      if (link === null || link === undefined || link.getAttribute('target') === '_blank') {
        return;
      }

      if (!window.confirm(UNSAVED_CHANGES_MESSAGE)) {
        event.preventDefault();
        event.stopPropagation();
      }
    };

    window.addEventListener('beforeunload', onBeforeUnload);
    document.addEventListener('click', onClick, true);

    return () => {
      window.removeEventListener('beforeunload', onBeforeUnload);
      document.removeEventListener('click', onClick, true);
    };
  }, [dirty]);
}
