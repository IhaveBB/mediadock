import { defineComponent, h, type PropType } from "vue";
import type { MediaDock, Transform } from "./index.js";

export function createMediaImage(media: MediaDock) {
  return defineComponent({
    name: "MediaImage",
    props: {
      src: { type: String, required: true },
      srcset: String,
      transform: Object as PropType<Transform>,
    },
    setup(props) {
      return () =>
        h("img", {
          srcset: props.srcset && media.srcset(props.srcset, props.transform),
          src: media.url(props.src, props.transform),
        });
    },
  });
}
