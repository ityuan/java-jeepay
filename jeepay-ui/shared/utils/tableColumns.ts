// Ant Design Vue 的拖拽列头仅支持数值宽度；百分比等 CSS 宽度保留布局用途。
export function prepareResizableColumns(columns: any[], enabled: boolean) {
  columns.forEach((column) => {
    if (typeof column.width === 'string') {
      const width = column.width.trim()
      if (/^\d+(?:\.\d+)?(?:px)?$/i.test(width)) {
        column.width = Number.parseFloat(width)
      }
    }
    column.resizable = enabled && typeof column.width === 'number' &&
      Number.isFinite(column.width) && column.width > 0

    if (column.children) {
      prepareResizableColumns(column.children, enabled)
    }
  })
}
