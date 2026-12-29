import i18next from '../i18next'

export const mapApiError = (
  status: number,
  message?: string,
  code?: string
) => {
  if (status === 403) {
    return i18next.t('common.session_expired')
  }

  if (status === 409 && message === 'VOLUME_BARCODE_ALREADY_EXISTS') {
    return i18next.t('volume_overview.barcode_already_exists')
  }

  if (
    status === 422 &&
    message === 'VOLUME_DATE_RANGE_EXCLUDES_ACTIVE_SPECIMEN'
  ) {
    return i18next.t('volume_overview.date_range_excludes_active_specimen')
  }

  if (status === 500 && code === 'PLANNING_TIMEOUT') {
    return i18next.t('plan_digitalization_modal.timeout')
  }

  if (status === 410 && message === 'Specimen sort has expired') {
    return i18next.t('specimens_overview.sort_expired')
  }

  if (status === 422 && message === 'Too many specimens to sort') {
    return i18next.t('specimens_overview.sort_too_many')
  }

  if (status >= 500 && status < 600) {
    return i18next.t('common.error_occurred_when_loading_data')
  }

  return undefined
}
