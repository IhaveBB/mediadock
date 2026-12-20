import { defineComponent, h, type PropType } from "vue";
import type { MediaDock, Transform } from "./index.js";

export function createMediaImage(media: MediaDock) {
  return defineComponent({
    name: "MediaImage",
    props: {
      src: { type: String, required: true },
      transform: Object as PropType<Transform>,
    },
    setup(props) {
      return () => h("img", { src: media.url(props.src, props.transform) });
    },
  });
}
