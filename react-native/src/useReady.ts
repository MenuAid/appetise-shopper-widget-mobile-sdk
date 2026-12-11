import { useEffect, useState } from 'react';

import AppetiseShopperModule from './AppetiseShopperModule';
import type { AppetiseReadiness } from './types';

const notReady: AppetiseReadiness = { isReady: false, notReadyReason: null };

/**
 * The widget's readiness, re-rendering when it changes. Subscribing warms the page, so the first
 * answer arrives without a separate `preload()`.
 */
export function useReady(): AppetiseReadiness {
  const [readiness, setReadiness] = useState(notReady);

  useEffect(() => {
    let active = true;
    // A change can land before the first read resolves; the change is newer, so it wins.
    let changed = false;
    const subscription = AppetiseShopperModule.addListener('onReadinessChange', (next) => {
      changed = true;
      setReadiness(next);
    });
    AppetiseShopperModule.getReadiness().then(
      (current) => {
        if (active && !changed) setReadiness(current);
      },
      (error: unknown) => console.error(error)
    );
    return () => {
      active = false;
      subscription.remove();
    };
  }, []);

  return readiness;
}
