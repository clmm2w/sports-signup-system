let xlsxPromise

export function loadXlsx() {
  if (!xlsxPromise) {
    xlsxPromise = import('xlsx').then((module) => (
      module.default?.read ? module.default : module
    ))
  }
  return xlsxPromise
}
