import { onBeforeUnmount, watch } from 'vue'

/**
 * 筛选条件变化后自动查询，不用再点「查询」按钮。
 *
 * <p>输入框每敲一个字符都会变，所以统一压 300ms 再发请求；
 * 下拉框、日期选择同样走这里，行为一致。页面卸载时清掉计时器。</p>
 *
 * @param getValues 返回参与筛选的字段数组的函数
 * @param run       真正发起查询的函数
 * @param wait      防抖毫秒数，默认 300
 */
export function useFilterAutoQuery(getValues, run, wait = 300) {
  let timer = null

  const clearTimer = () => {
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
  }

  const stop = watch(getValues, () => {
    clearTimer()
    timer = setTimeout(() => {
      timer = null
      run()
    }, wait)
  })

  onBeforeUnmount(() => {
    clearTimer()
    stop()
  })
}
