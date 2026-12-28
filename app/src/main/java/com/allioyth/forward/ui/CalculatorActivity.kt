package com.allioyth.forward.ui

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.allioyth.forward.AllioythApp
import com.allioyth.forward.R
import com.allioyth.forward.calculator.CalculatorState
import com.allioyth.forward.databinding.ActivityCalculatorBinding
import com.allioyth.forward.security.PinManager

/**
 * Launcher screen disguised as a regular calculator.
 *
 * - If no PIN is set (or the disguise is disabled in Settings), it immediately opens MainActivity.
 * - Once a PIN is configured, the app always starts here as a fully working calculator.
 * - Typing the exact PIN (4-6 digits) and pressing "=" unlocks and opens the Allioyth dashboard.
 * - Any other calculation behaves exactly like a normal calculator.
 */
class CalculatorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCalculatorBinding
    private val app by lazy { AllioythApp.instance }
    private val config by lazy { app.config }
    private val pinManager by lazy { app.pinManager }
    private val state = CalculatorState()
    private var forwardedToMain = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (shouldBypassCalculator()) {
            forwardToMain()
            return
        }

        binding = ActivityCalculatorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        savedInstanceState?.let { saved ->
            state.restoreState(
                saved.getString(KEY_EXPRESSION, ""),
                saved.getString(KEY_LAST_EXPRESSION, ""),
                saved.getBoolean(KEY_JUST_EVALUATED, false)
            )
        }

        bindKeys()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Never reveal the dashboard underneath by pressing Back on the calculator.
                moveTaskToBack(true)
            }
        })

        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::binding.isInitialized) {
            outState.putString(KEY_EXPRESSION, state.expression)
            outState.putString(KEY_LAST_EXPRESSION, state.lastExpression)
            outState.putBoolean(KEY_JUST_EVALUATED, state.justEvaluated)
        }
    }

    override fun onResume() {
        super.onResume()
        if (shouldBypassCalculator()) {
            forwardToMain()
            return
        }
        // Every time the calculator face is on screen, the vault is locked.
        if (pinManager.isPinEnabled()) {
            pinManager.lockNow()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (shouldBypassCalculator()) {
            forwardToMain()
        } else if (::binding.isInitialized) {
            pinManager.lockNow()
            render()
        }
    }

    private fun shouldBypassCalculator(): Boolean =
        !pinManager.isPinEnabled() || !config.calculatorDisguiseEnabled

    private fun forwardToMain() {
        if (forwardedToMain) return
        forwardedToMain = true
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        )
        finish()
    }

    private fun bindKeys() {
        val digits = mapOf(
            binding.btnCalc0 to '0',
            binding.btnCalc1 to '1',
            binding.btnCalc2 to '2',
            binding.btnCalc3 to '3',
            binding.btnCalc4 to '4',
            binding.btnCalc5 to '5',
            binding.btnCalc6 to '6',
            binding.btnCalc7 to '7',
            binding.btnCalc8 to '8',
            binding.btnCalc9 to '9'
        )
        for ((button, digit) in digits) {
            button.setOnClickListener {
                tap(button)
                state.pressDigit(digit)
                render()
            }
        }

        binding.btnCalcDot.setOnClickListener {
            tap(it)
            state.pressDot()
            render()
        }
        binding.btnCalcClear.setOnClickListener {
            tap(it)
            state.clearAll()
            render()
        }
        binding.btnCalcParen.setOnClickListener {
            tap(it)
            state.pressParenthesis()
            render()
        }
        binding.btnCalcPercent.setOnClickListener {
            tap(it)
            state.pressPercent()
            render()
        }
        binding.btnCalcDivide.setOnClickListener {
            tap(it)
            state.pressOperator('÷')
            render()
        }
        binding.btnCalcMultiply.setOnClickListener {
            tap(it)
            state.pressOperator('×')
            render()
        }
        binding.btnCalcSubtract.setOnClickListener {
            tap(it)
            state.pressOperator('−')
            render()
        }
        binding.btnCalcAdd.setOnClickListener {
            tap(it)
            state.pressOperator('+')
            render()
        }
        binding.btnCalcBackspace.setOnClickListener {
            tap(it)
            state.pressBackspace()
            render()
        }
        binding.btnCalcBackspace.setOnLongClickListener {
            tap(it)
            state.clearAll()
            render()
            true
        }
        binding.btnCalcEquals.setOnClickListener {
            tap(it)
            onEqualsPressed()
            render()
        }
    }

    private fun tap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /**
     * A pure 4-6 digit expression is treated as a potential PIN. Wrong guesses simply
     * compute like a normal calculator without showing any vault hint.
     */
    private fun onEqualsPressed() {
        val candidate = state.rawExpressionForUnlock()
        if (candidate != null && candidate.length in 4..6 && candidate.all { it.isDigit() }) {
            when (pinManager.verifyPin(candidate)) {
                is PinManager.VerifyResult.Success -> {
                    unlockAndOpenMain()
                    return
                }
                else -> Unit
            }
        }
        state.pressEquals()
    }

    private fun unlockAndOpenMain() {
        pinManager.markUnlocked()
        state.clearAll()
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        )
        finish()
    }

    private fun render() {
        binding.tvHistory.text = state.historyText()
        binding.tvExpression.text = state.displayText()
        binding.tvExpression.setTextColor(
            ContextCompat.getColor(
                this,
                if (state.errorMessage != null) R.color.calc_error else R.color.calc_text
            )
        )
        val preview = state.previewText()
        if (preview.isNullOrEmpty()) {
            binding.tvPreview.text = ""
            binding.tvPreview.visibility = View.INVISIBLE
        } else {
            binding.tvPreview.text = preview
            binding.tvPreview.visibility = View.VISIBLE
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!::binding.isInitialized || shouldBypassCalculator()) {
            return super.onKeyDown(keyCode, event)
        }
        val handled = when (keyCode) {
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> pressDigitKey('0')
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> pressDigitKey('1')
            KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> pressDigitKey('2')
            KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> pressDigitKey('3')
            KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> pressDigitKey('4')
            KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> pressDigitKey('5')
            KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> pressDigitKey('6')
            KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> pressDigitKey('7')
            KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> pressDigitKey('8')
            KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> pressDigitKey('9')
            KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_NUMPAD_DOT -> {
                state.pressDot()
                true
            }
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> {
                state.pressOperator('+')
                true
            }
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> {
                state.pressOperator('−')
                true
            }
            KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> {
                state.pressOperator('×')
                true
            }
            KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_NUMPAD_DIVIDE -> {
                state.pressOperator('÷')
                true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_EQUALS,
            KeyEvent.KEYCODE_NUMPAD_EQUALS -> {
                onEqualsPressed()
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                state.pressBackspace()
                true
            }
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_CLEAR -> {
                state.clearAll()
                true
            }
            else -> false
        }
        if (handled) {
            render()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun pressDigitKey(digit: Char): Boolean {
        state.pressDigit(digit)
        return true
    }

    companion object {
        private const val KEY_EXPRESSION = "calc_expression"
        private const val KEY_LAST_EXPRESSION = "calc_last_expression"
        private const val KEY_JUST_EVALUATED = "calc_just_evaluated"
    }
}
