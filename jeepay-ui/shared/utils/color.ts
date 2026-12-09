import { TinyColor } from '@ctrl/tinycolor'

// 原生颜色输入框需要 #rrggbb；仅转换显示值，不改写接口返回的数据。
export function toColorInputValue(value: string | null | undefined): string {
  const color = new TinyColor(value || '')
  return color.isValid ? color.toHexString() : '#000000'
}
