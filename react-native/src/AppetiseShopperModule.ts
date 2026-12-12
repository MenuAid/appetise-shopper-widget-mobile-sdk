import { NativeModule, requireNativeModule } from 'expo';

import type {
  AppetiseConfiguration,
  AppetiseEventPayload,
  AppetiseIngredient,
  AppetiseReadiness,
  AppetiseRecipe,
} from './types';

type Events = {
  onReadinessChange(readiness: AppetiseReadiness): void;
  onWidgetEvent(event: { name: string; payload: AppetiseEventPayload }): void;
};

declare class AppetiseShopperModule extends NativeModule<Events> {
  configure(configuration: AppetiseConfiguration): void;
  preload(): void;
  getReadiness(): Promise<AppetiseReadiness>;
  open(items: AppetiseIngredient[], externalRef?: string): void;
  openRecipe(recipe: AppetiseRecipe): void;
  close(): void;
  startObservingEvent(name: string): void;
  stopObservingEvent(name: string): void;
}

export default requireNativeModule<AppetiseShopperModule>('AppetiseShopper');
