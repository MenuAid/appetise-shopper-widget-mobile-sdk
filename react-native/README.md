# Appetise Shopper for React Native

An Expo module that wraps the native [Appetise Shopper SDKs](../README.md). The widget opens in
the same native sheet as it does in a native app.

> **Not public yet.** The package is published to GitHub Packages for internal testing only.

Requires Expo SDK 58+ with a development build or `expo prebuild`. Expo Go and web aren't
supported.

## Install

Add the `@menuaid` scope to your `.npmrc` (npm, pnpm and Yarn 1), with a GitHub token that has `read:packages` in
`NODE_AUTH_TOKEN`:

```ini
@menuaid:registry=https://npm.pkg.github.com
//npm.pkg.github.com/:_authToken=${NODE_AUTH_TOKEN}
```

```bash
npx expo install @menuaid/appetise-shopper-react-native
```

As with the native SDKs, Appetise has to add your app's bundle ID and package name to your partner
account first. The package version is also the version of the native SDKs it includes.

## Use

```tsx
import { Button } from 'react-native';
import * as Appetise from '@menuaid/appetise-shopper-react-native';

// Once, at launch. countryCode and debug work as in the native SDKs.
Appetise.configure({ partner: 'your-partner-id' });

function ShopButton() {
  // Preloads the widget, and re-renders when readiness changes.
  const { isReady } = Appetise.useReady();
  if (!isReady) return null;

  return (
    <Button
      title="Shop ingredients"
      onPress={() =>
        Appetise.open([{ raw: '400g spaghetti' }, { name: 'eggs', quantity: 2 }], 'your-ref')
      }
    />
  );
}
```

The second argument to `open` is your own optional reference. Open a recipe instead with
`Appetise.openRecipe({ name, ingredients, externalRef })`, or `{ text, externalRef }`.
`Appetise.close()` closes the sheet from your code.

`useReady()` also returns `notReadyReason`, with the same values as the
[native SDKs](../README.md#2-preload-and-show-your-button-only-when-the-widget-is-ready). Outside
components, call `Appetise.preload()` early, then use `Appetise.onReadinessChange(listener)`, or
`await Appetise.getReadiness()`. Calling `configure` with a different configuration replaces it,
and readiness starts over once any open sheet closes.

### Events

```ts
const subscription = Appetise.addListener('embed_opened', (payload) => {});
subscription.remove();
```

Payloads are plain objects. New widget events work without an SDK update.

## Example app

`example/` is a recipe screen built against this repo's native SDKs. With a partner that lists the
bundle ID `com.appetise.tester`:

```bash
cd react-native && npm install && cd example && npm install
EXPO_PUBLIC_APPETISE_PARTNER=your-partner-id npx expo run:ios   # or run:android
```
