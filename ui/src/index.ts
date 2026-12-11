import { definePlugin } from "@halo-dev/ui-shared";

export default definePlugin({
  components: {},
  routes: [],
  extensionPoints: {
    "default:editor:extension:create": async () => {
      const { PrivacyImageExtension } = await import("./editor");
      return [PrivacyImageExtension];
    },
  },
});
