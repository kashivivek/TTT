import { graph, type Publisher } from "./graph";

export const facebook: Publisher = {
  id: "facebook",
  enabled: () => !!(process.env.FB_PAGE_ID && process.env.FB_PAGE_ACCESS_TOKEN),
  async publish({ caption, imageUrls }) {
    const page = process.env.FB_PAGE_ID!;
    const token = process.env.FB_PAGE_ACCESS_TOKEN!;

    const photos: string[] = [];
    for (const url of imageUrls.slice(0, 10)) {
      const p = await graph<{ id: string }>("POST", `/${page}/photos`, token, { url, published: "false" });
      photos.push(p.id);
    }
    const params: Record<string, string> = { message: caption };
    photos.forEach((id, i) => (params[`attached_media[${i}]`] = JSON.stringify({ media_fbid: id })));
    const post = await graph<{ id: string }>("POST", `/${page}/feed`, token, params);
    return { id: post.id, url: `https://www.facebook.com/${post.id}` };
  },
};
