const unsupported = () =>
  Promise.reject(new Error('@menuaid/appetise-shopper-react-native is not supported on web.'));

export default { configure: unsupported, preload: unsupported, open: unsupported };
