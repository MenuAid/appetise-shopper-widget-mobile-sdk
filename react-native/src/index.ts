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

type EventListener = (payload: AppetiseEventPayload) => void;

// Listeners per event name. Native observes a name from its first listener until its last is gone.
const listeners = new Map<string, Set<EventListener>>();
let widgetEvents: Subscription | null = null;

/**
 * The web SDK's public events, e.g. `embed_opened`, with their payloads. Any event name works,
 * including ones added to the widget after this release.
 */
export function addListener(event: string, listener: EventListener): Subscription {
  // Wrapped, so adding the same function twice gives two independent subscriptions.
  const entry: EventListener = (payload) => listener(payload);
  let named = listeners.get(event);
  if (!named) {
    AppetiseShopperModule.startObservingEvent(event);
    named = new Set();
    listeners.set(event, named);
  }
  named.add(entry);
  widgetEvents ??= AppetiseShopperModule.addListener('onWidgetEvent', ({ name, payload }) => {
    // A copy, so a listener added during this event waits for the next one. One removed during it
    // is skipped.
    const named = listeners.get(name);
    for (const l of [...(named ?? [])]) {
      if (!named?.has(l)) continue;
      try {
        l(payload);
      } catch (error) {
        // Reported as uncaught, without keeping the event from the other listeners.
        setTimeout(() => {
          throw error;
        });
      }
    }
  });

  return {
    remove() {
      if (!named.delete(entry) || named.size > 0) return;
      listeners.delete(event);
      AppetiseShopperModule.stopObservingEvent(event);
      if (listeners.size === 0) {
        widgetEvents?.remove();
        widgetEvents = null;
      }
    },
  };
}
