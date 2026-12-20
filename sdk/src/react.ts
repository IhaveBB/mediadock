import { createElement, type ReactElement, type ImgHTMLAttributes } from "react";
import type { MediaDock, Transform } from "./index.js";

type Props = ImgHTMLAttributes<HTMLImageElement> & {
  src: string;
  transform?: Transform;
};
export function createMediaImage(media: MediaDock) {
  return function MediaImage({ src, transform, ...attrs }: Props): ReactElement {
    return createElement("img", { ...attrs, src: media.url(src, transform) });
  };
}
