import AppetiseShopperModule from './AppetiseShopperModule';
import type {
  AppetiseConfiguration,
  AppetiseEventPayload,
  AppetiseIngredient,
  AppetiseReadiness,
  AppetiseRecipe,
  Subscription,
} from './types';

export type * from './types';
export { useReady } from './useReady';

/** Cheap: call once, early. A new configuration resets readiness until the new page answers. */
export function configure(configuration: AppetiseConfiguration): void {
  AppetiseShopperModule.configure(configuration);
}

/** Warms the page and asks whether the widget may draw. Subscribing to readiness does this too. */
export function preload(): void {
  AppetiseShopperModule.preload();
}

/** The current readiness, read from the native SDK. */
export function getReadiness(): Promise<AppetiseReadiness> {
  return AppetiseShopperModule.getReadiness();
}

/** `externalRef` is your own reference for this list, returned unchanged on its session. */
export function open(items: AppetiseIngredient[], externalRef?: string): void {
  AppetiseShopperModule.open(items, externalRef);
}

export function openRecipe(recipe: AppetiseRecipe): void {
  AppetiseShopperModule.openRecipe(recipe);
}

/** Ends the shop and dismisses the sheet. */
export function close(): void {
  AppetiseShopperModule.close();
}

export function onReadinessChange(listener: (readiness: AppetiseReadiness) => void): Subscription {
  return AppetiseShopperModule.addListener('onReadinessChange', listener);
}

// Listeners per event name, so the native subscription starts with the first and ends with the last.
const counts = new Map<string, number>();

/**
 * The web SDK's public events, e.g. `embed_opened`, with their payloads. Any event name works,
 * including ones added to the widget after this release.
 */
export function addListener(
  event: string,
  listener: (payload: AppetiseEventPayload) => void
): Subscription {
  const subscription = AppetiseShopperModule.addListener('onWidgetEvent', ({ name, payload }) => {
    if (name === event) listener(payload);
  });
  const count = counts.get(event) ?? 0;
  counts.set(event, count + 1);
  if (count === 0) AppetiseShopperModule.startObservingEvent(event);

  let removed = false;
  return {
    remove() {
      if (removed) return;
      removed = true;
      subscription.remove();
      const left = (counts.get(event) ?? 1) - 1;
      if (left > 0) {
        counts.set(event, left);
      } else {
        counts.delete(event);
        AppetiseShopperModule.stopObservingEvent(event);
      }
    },
  };
}
