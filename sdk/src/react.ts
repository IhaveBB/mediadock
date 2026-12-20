import {
  createElement,
  type ReactElement,
  type ImgHTMLAttributes,
} from "react";
import type { MediaDock, Transform } from "./index.js";

type Props = ImgHTMLAttributes<HTMLImageElement> & {
  src: string;
  transform?: Transform;
};
export function createMediaImage(media: MediaDock) {
  return function MediaImage({
    src,
    srcSet,
    transform,
    ...attrs
  }: Props): ReactElement {
    return createElement("img", {
      ...attrs,
      srcSet: srcSet && media.srcset(srcSet, transform),
      src: media.url(src, transform),
    });
  };
}
