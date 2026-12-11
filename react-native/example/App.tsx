import * as Appetise from '@menuaid/appetise-shopper-react-native';
import { useEffect, useState } from 'react';
import { Button, ScrollView, StyleSheet, Text, View } from 'react-native';

// The example app: a recipe screen with a Shop button gated on readiness, as a partner would
// build it. For local development, set the EXPO_PUBLIC_APPETISE_* variables.
Appetise.configure({
  partner: process.env.EXPO_PUBLIC_APPETISE_PARTNER || 'your-partner-id',
  countryCode: 'NZ',
  // An unset or empty variable keeps the SDK's default.
  apiBase: process.env.EXPO_PUBLIC_APPETISE_API_BASE || undefined,
  hostedPage: process.env.EXPO_PUBLIC_APPETISE_HOSTED_PAGE || undefined,
  debug: true,
});

const ingredients = [
  '400g spaghetti',
  '50g butter',
  '250g chestnut mushrooms, sliced',
  '300ml cream',
];

const events = ['embed_opened', 'embed_error', 'embed_basket_viewed', 'embed_checkout_started'];

function shopIngredients() {
  Appetise.open(ingredients.map((raw) => ({ raw })));
}

function shopRecipe() {
  Appetise.openRecipe({
    name: 'Creamy mushroom pasta',
    ingredients: [{ raw: '400g spaghetti' }, { raw: '300ml cream' }],
    externalRef: 'example-recipe-1',
  });
}

export default function App() {
  const { isReady, notReadyReason } = Appetise.useReady();
  const [log, setLog] = useState<string[]>([]);

  useEffect(() => {
    const subscriptions = events.map((name) =>
      Appetise.addListener(name, () => setLog((lines) => [...lines, name]))
    );
    return () => subscriptions.forEach((subscription) => subscription.remove());
  }, []);

  // Dev only: lets a script open the sheet on a simulator, which can't tap.
  useEffect(() => {
    if (!isReady || process.env.EXPO_PUBLIC_APPETISE_AUTO_OPEN !== '1') return;
    const timer = setTimeout(shopIngredients, 1000);
    return () => clearTimeout(timer);
  }, [isReady]);

  return (
    <ScrollView contentContainerStyle={styles.screen}>
      <Text style={styles.title}>Recipes</Text>

      <Text style={styles.heading}>Creamy mushroom pasta</Text>
      {ingredients.map((line) => (
        <Text key={line} style={styles.line}>
          {line}
        </Text>
      ))}

      <View style={styles.actions}>
        {isReady ? (
          <>
            <Button testID="shop" title="Shop ingredients" onPress={shopIngredients} />
            <Button title="Shop as a recipe" onPress={shopRecipe} />
          </>
        ) : (
          <Text style={styles.muted}>
            {notReadyReason ? `Not ready: ${notReadyReason}` : 'Checking…'}
          </Text>
        )}
      </View>

      {log.length > 0 && (
        <>
          <Text style={styles.heading}>Events</Text>
          {log.map((line, index) => (
            <Text key={index} style={styles.event}>
              {line}
            </Text>
          ))}
        </>
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { paddingTop: 80, paddingHorizontal: 20, paddingBottom: 40, gap: 6 },
  title: { fontSize: 32, fontWeight: '700', marginBottom: 12 },
  heading: {
    fontSize: 13,
    fontWeight: '600',
    color: '#6b6b6b',
    marginTop: 16,
    textTransform: 'uppercase',
  },
  line: { fontSize: 17 },
  actions: { marginTop: 16, gap: 8, alignItems: 'flex-start' },
  muted: { fontSize: 17, color: '#8a8a8a' },
  event: { fontSize: 12 },
});
