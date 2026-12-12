# Appetise Shopper for React Native

An Expo module that wraps the native [Appetise Shopper SDKs](../README.md). The widget opens in
the same native sheet as it does in a native app.

> **Not public yet.** The package is published to GitHub Packages for internal testing only.

Requires Expo SDK 58+ with a development build or `expo prebuild`. Expo Go and web aren't
supported.

## Install

With GitHub Packages set up for the `@menuaid` scope in your `.npmrc`:

```bash
npx expo install @menuaid/appetise-shopper-react-native
```

As with the native SDKs, Appetise has to add your app's bundle ID and package name to your partner
account first.

## Use

```tsx
import { Button } from 'react-native';
import * as Appetise from '@menuaid/appetise-shopper-react-native';

// Once, at launch.
Appetise.configure({ partner: 'your-partner-id' });

function ShopButton() {
  // Re-renders when readiness changes. Show the button only when it's ready.
  const { isReady } = Appetise.useReady();
  if (!isReady) return null;

  return (
    <Button
      title="Shop ingredients"
      onPress={() => Appetise.open([{ raw: '400g spaghetti' }, { name: 'eggs', quantity: 2 }])}
    />
  );
}
```

Open a recipe instead with `Appetise.openRecipe({ name, ingredients, externalRef })`, or
`{ text, externalRef }`. `Appetise.close()` closes the sheet from your code.

### Events

```ts
const subscription = Appetise.addListener('embed_opened', (payload) => {});
subscription.remove();
```

Any of the widget's event names works, including ones added after this release.
`Appetise.onReadinessChange(listener)` and `Appetise.getReadiness()` cover readiness outside
React components.

## Example app

`example/` is a recipe screen built against this repo's native SDKs. With a partner that lists the
bundle ID `com.appetise.tester`:

```bash
cd react-native && npm install && cd example && npm install
EXPO_PUBLIC_APPETISE_PARTNER=your-partner-id npx expo run:ios   # or run:android
```
