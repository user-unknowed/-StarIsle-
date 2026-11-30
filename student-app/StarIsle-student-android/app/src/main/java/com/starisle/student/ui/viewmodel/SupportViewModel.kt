package com.starisle.student.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starisle.student.data.api.SupportOrder
import com.starisle.student.data.repo.StudentRepository
import com.starisle.student.util.DeviceIdentity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import retrofit2.HttpException
import javax.inject.Inject

/** 支持订单支付状态（与后端 trade_status 对齐） */
object SupportTradeStatus {
    const val WAIT_BUYER_PAY = "WAIT_BUYER_PAY"
    const val TRADE_SUCCESS = "TRADE_SUCCESS"
    const val TRADE_FINISHED = "TRADE_FINISHED"
    const val TRADE_CLOSED = "TRADE_CLOSED"
}

/** 支持一下页面 UI 状态 */
data class SupportUiState(
    val generating: Boolean = false,
    val order: SupportOrder? = null,
    val paid: Boolean = false,
    val error: String? = null,
)

/**
 * 「支持一下」ViewModel：支付宝订单码预下单与支付状态查询。
 *
 * 支付结果只以查询接口为准（前台状态不可信）；
 * 金额由后端校验（0.01~200 元，未成年人保护上限）。
 */
@HiltViewModel
class SupportViewModel @Inject constructor(
    private val studentRepository: StudentRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SupportUiState())
    val uiState: StateFlow<SupportUiState> = _uiState.asStateFlow()

    /** 生成付款二维码（预下单） */
    fun generate(amount: Double) {
        if (_uiState.value.generating) return
        _uiState.value = SupportUiState(generating = true)
        viewModelScope.launch {
            runCatching {
                studentRepository.createSupportOrder(
                    userId = DeviceIdentity.userId(appContext),
                    amount = amount,
                )
            }.onSuccess { order ->
                _uiState.value = SupportUiState(order = order)
            }.onFailure { e ->
                _uiState.value = SupportUiState(error = friendlyError(e))
            }
        }
    }

    /** 查询支付状态；成功类状态置为已支付 */
    fun refreshStatus() {
        val current = _uiState.value.order ?: return
        if (_uiState.value.paid) return
        viewModelScope.launch {
            runCatching {
                studentRepository.querySupportOrder(current.outTradeNo)
            }.onSuccess { latest ->
                val paid = latest.status == SupportTradeStatus.TRADE_SUCCESS ||
                    latest.status == SupportTradeStatus.TRADE_FINISHED
                _uiState.value = _uiState.value.copy(order = latest, paid = paid, error = null)
            }.onFailure { e ->
                // 轮询失败不打断页面，仅记录错误提示
                _uiState.value = _uiState.value.copy(error = friendlyError(e))
            }
        }
    }

    /** 放弃当前订单，回到金额选择 */
    fun reset() {
        _uiState.value = SupportUiState()
    }

    /** 从 Retrofit 异常中提取后端 detail（如「支付功能暂未开通」） */
    private fun friendlyError(e: Throwable): String {
        if (e is HttpException) {
            try {
                val body = e.response()?.errorBody()?.string()
                if (!body.isNullOrBlank()) {
                    val detail = JSONObject(body).optString("detail")
                    if (detail.isNotBlank()) return detail
                }
            } catch (_: Exception) {
                // 忽略解析失败，走兜底文案
            }
        }
        return "支付服务暂不可用，请稍后重试"
    }
}
