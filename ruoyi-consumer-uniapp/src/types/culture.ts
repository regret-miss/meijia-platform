// 文化元素公开目录（CultureContentTypes 公开投影）

export interface Story {
  title: string
  body: string
  sourceReference: string
  attribution: string
}

export interface PublicCard {
  id: string
  elementId: string
  name: string
  description: string
  story: Story | null
  contentHash: string
}

export interface CatalogPage {
  items: PublicCard[]
  nextAfterId: string | null
}