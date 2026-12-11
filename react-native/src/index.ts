import AppetiseShopperModule from './AppetiseShopperModule';

// T3 prototype of the JavaScript API. T4 adds the full types, `useReady` and tests.

export type AppetiseConfiguration = {
  partner: string;
  countryCode?: string;
  apiBase?: string;
  hostedPage?: string;
  debug?: boolean;
};

export type AppetiseIngredient =
  | { raw: string }
  | { name: string; quantity?: number; unit?: string };

export type AppetiseRecipe =
  | {
      name: string;
      ingredients: AppetiseIngredient[];
      externalRef: string;
      servings?: number;
      imageUrl?: string;
    }
  | { text: string; externalRef: string; name?: string };

export type AppetiseReadiness = { isReady: boolean; notReadyReason: string | null };

export type Subscription = { remove(): void };

export const configure = (configuration: AppetiseConfiguration) =>
  AppetiseShopperModule.configure(configuration);
export const preload = () => AppetiseShopperModule.preload();
export const getReadiness = () => AppetiseShopperModule.getReadiness();
export const open = (items: AppetiseIngredient[], externalRef?: string) =>
  AppetiseShopperModule.open(items, externalRef);
export const openRecipe = (recipe: AppetiseRecipe) => AppetiseShopperModule.openRecipe(recipe);
export const close = () => AppetiseShopperModule.close();

export function onReadinessChange(listener: (readiness: AppetiseReadiness) => void): Subscription {
  return AppetiseShopperModule.addListener('onReadinessChange', listener);
}

// Listeners per event name, so the native subscription starts with the first and ends with the last.
const counts = new Map<string, number>();

export function addListener(
  event: string,
  listener: (payload: Record<string, unknown>) => void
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
