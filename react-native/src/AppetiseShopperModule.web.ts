const message = '@menuaid/appetise-shopper-react-native is not supported on web.';

function unsupported(): never {
  throw new Error(message);
}

export default {
  configure: unsupported,
  preload: unsupported,
  getReadiness: () => Promise.reject(new Error(message)),
  open: unsupported,
  openRecipe: unsupported,
  close: unsupported,
  addListener: unsupported,
  startObservingEvent: unsupported,
  stopObservingEvent: unsupported,
};
