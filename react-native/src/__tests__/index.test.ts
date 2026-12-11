import { act, renderHook } from '@testing-library/react-native';

type Listener = (event: any) => void;

// A fake native module that records calls and lets a test emit its events.
const listeners = new Map<string, Set<Listener>>();
const mockModule = {
  configure: jest.fn(),
  preload: jest.fn(),
  getReadiness: jest.fn(),
  open: jest.fn(),
  openRecipe: jest.fn(),
  close: jest.fn(),
  startObservingEvent: jest.fn(),
  stopObservingEvent: jest.fn(),
  addListener: jest.fn((name: string, listener: Listener) => {
    if (!listeners.has(name)) listeners.set(name, new Set());
    listeners.get(name)!.add(listener);
    return { remove: () => listeners.get(name)!.delete(listener) };
  }),
};

function emit(name: string, event: unknown) {
  listeners.get(name)?.forEach((listener) => listener(event));
}

jest.mock('../AppetiseShopperModule', () => ({ __esModule: true, default: mockModule }));

// Required after the mock is set up: an import would be hoisted above it.
const Appetise: typeof import('../index') = require('../index');

// Listener counts live in the module, so each test removes what it adds.
const subscriptions: { remove(): void }[] = [];
function listen(event: string, listener: (payload: Record<string, unknown>) => void) {
  const subscription = Appetise.addListener(event, listener);
  subscriptions.push(subscription);
  return subscription;
}

afterEach(() => subscriptions.splice(0).forEach((subscription) => subscription.remove()));

beforeEach(() => {
  jest.clearAllMocks();
  listeners.clear();
  mockModule.getReadiness.mockResolvedValue({ isReady: false, notReadyReason: null });
});

describe('calls', () => {
  it('passes arguments to the native module unchanged', () => {
    const configuration = { partner: 'partner-id', countryCode: 'NZ', debug: true };
    Appetise.configure(configuration);
    expect(mockModule.configure).toHaveBeenCalledWith(configuration);

    const items = [{ raw: '400g spaghetti' }, { name: 'eggs', quantity: 2 }];
    Appetise.open(items, 'list-1');
    expect(mockModule.open).toHaveBeenCalledWith(items, 'list-1');

    Appetise.open(items);
    expect(mockModule.open).toHaveBeenLastCalledWith(items, undefined);

    const recipe = { name: 'Pasta', ingredients: items, externalRef: 'recipe-12', servings: 4 };
    Appetise.openRecipe(recipe);
    expect(mockModule.openRecipe).toHaveBeenCalledWith(recipe);

    Appetise.preload();
    Appetise.close();
    expect(mockModule.preload).toHaveBeenCalledTimes(1);
    expect(mockModule.close).toHaveBeenCalledTimes(1);
  });

  it('reads readiness from the native module', async () => {
    mockModule.getReadiness.mockResolvedValue({ isReady: false, notReadyReason: 'disabled' });
    await expect(Appetise.getReadiness()).resolves.toEqual({
      isReady: false,
      notReadyReason: 'disabled',
    });
  });
});

describe('addListener', () => {
  it('delivers only the named event', () => {
    const opened = jest.fn();
    listen('embed_opened', opened);

    emit('onWidgetEvent', { name: 'embed_error', payload: { code: 'x' } });
    emit('onWidgetEvent', { name: 'embed_opened', payload: { externalRef: 'list-1' } });

    expect(opened).toHaveBeenCalledTimes(1);
    expect(opened).toHaveBeenCalledWith({ externalRef: 'list-1' });
  });

  it('observes natively from the first listener to the last', () => {
    const first = listen('embed_opened', jest.fn());
    const second = listen('embed_opened', jest.fn());
    expect(mockModule.startObservingEvent).toHaveBeenCalledTimes(1);
    expect(mockModule.startObservingEvent).toHaveBeenCalledWith('embed_opened');

    first.remove();
    expect(mockModule.stopObservingEvent).not.toHaveBeenCalled();

    second.remove();
    expect(mockModule.stopObservingEvent).toHaveBeenCalledWith('embed_opened');
  });

  it('stops delivering after remove(), and a second remove() does nothing', () => {
    const kept = jest.fn();
    const dropped = jest.fn();
    listen('embed_opened', kept);
    const subscription = listen('embed_opened', dropped);

    subscription.remove();
    subscription.remove();
    emit('onWidgetEvent', { name: 'embed_opened', payload: {} });

    expect(dropped).not.toHaveBeenCalled();
    expect(kept).toHaveBeenCalledTimes(1);
    // The remaining listener still holds the native subscription.
    expect(mockModule.stopObservingEvent).not.toHaveBeenCalled();
  });
});

describe('onReadinessChange', () => {
  it('delivers changes until removed', () => {
    const listener = jest.fn();
    const subscription = Appetise.onReadinessChange(listener);

    emit('onReadinessChange', { isReady: true, notReadyReason: null });
    subscription.remove();
    emit('onReadinessChange', { isReady: false, notReadyReason: 'disabled' });

    expect(listener).toHaveBeenCalledTimes(1);
    expect(listener).toHaveBeenCalledWith({ isReady: true, notReadyReason: null });
  });
});

describe('useReady', () => {
  it('starts not ready, then takes the current readiness', async () => {
    mockModule.getReadiness.mockResolvedValue({ isReady: true, notReadyReason: null });
    const { result } = await renderHook(() => Appetise.useReady());

    expect(result.current).toEqual({ isReady: true, notReadyReason: null });
  });

  it('re-renders on a change', async () => {
    const { result } = await renderHook(() => Appetise.useReady());

    await act(async () =>
      emit('onReadinessChange', { isReady: false, notReadyReason: 'no_stores' })
    );

    expect(result.current).toEqual({ isReady: false, notReadyReason: 'no_stores' });
  });

  it('keeps a change that lands before the first read resolves', async () => {
    let resolve!: (value: unknown) => void;
    mockModule.getReadiness.mockReturnValue(new Promise((r) => (resolve = r)));
    const { result } = await renderHook(() => Appetise.useReady());

    await act(async () => emit('onReadinessChange', { isReady: true, notReadyReason: null }));
    await act(async () => resolve({ isReady: false, notReadyReason: null }));

    expect(result.current).toEqual({ isReady: true, notReadyReason: null });
  });

  it('unsubscribes on unmount', async () => {
    const { unmount } = await renderHook(() => Appetise.useReady());
    expect(listeners.get('onReadinessChange')?.size).toBe(1);

    await act(async () => unmount());

    expect(listeners.get('onReadinessChange')?.size).toBe(0);
  });
});
