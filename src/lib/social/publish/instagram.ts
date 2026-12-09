import { graph, sleep, type Publisher } from "./graph";

async function waitFinished(id: string, token: string) {
  for (let i = 0; i < 12; i++) {
    const { status_code } = await graph<{ status_code?: string }>("GET", `/${id}`, token, { fields: "status_code" });
    if (status_code === "FINISHED") return;
    if (status_code === "ERROR" || status_code === "EXPIRED") throw new Error(`Instagram container ${status_code}`);
    await sleep(2500);
  }
  throw new Error("Instagram container not ready in time");
}

export const instagram: Publisher = {
  id: "instagram",
  enabled: () => !!(process.env.IG_USER_ID && process.env.IG_ACCESS_TOKEN),
  async publish({ caption, imageUrls }) {
    const user = process.env.IG_USER_ID!;
    const token = process.env.IG_ACCESS_TOKEN!;

    let creation: string;
    if (imageUrls.length === 1) {
      creation = (await graph<{ id: string }>("POST", `/${user}/media`, token, { image_url: imageUrls[0], caption })).id;
    } else {
      // In parallel: Instagram fetches every image from our server, which is the slow part (order is preserved).
      const children = await Promise.all(
        imageUrls.slice(0, 10).map(async (url) => {
          const c = await graph<{ id: string }>("POST", `/${user}/media`, token, { image_url: url, is_carousel_item: "true" });
          await waitFinished(c.id, token);
          return c.id;
        })
      );
      creation = (await graph<{ id: string }>("POST", `/${user}/media`, token, { media_type: "CAROUSEL", children: children.join(","), caption })).id;
    }
    await waitFinished(creation, token);
    const { id } = await graph<{ id: string }>("POST", `/${user}/media_publish`, token, { creation_id: creation });
    const { permalink } = await graph<{ permalink?: string }>("GET", `/${id}`, token, { fields: "permalink" }).catch(() => ({ permalink: undefined }));
    return { id, url: permalink };
  },
};
