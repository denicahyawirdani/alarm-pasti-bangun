package id.pastibangun.engine

import kotlin.random.Random

data class MathProblem(val text: String, val answer: Int)

object MathChallenge {
    fun generate(difficulty: Int, random: Random): MathProblem = when (difficulty.coerceIn(1, 3)) {
        1 -> {
            val a = random.nextInt(10, 60); val b = random.nextInt(10, 60)
            MathProblem("$a + $b", a + b)
        }
        2 -> {
            val a = random.nextInt(12, 40); val b = random.nextInt(3, 10)
            val c = random.nextInt(10, 90)
            MathProblem("$a × $b + $c", a * b + c)
        }
        else -> {
            val a = random.nextInt(13, 30); val b = random.nextInt(6, 16)
            val c = random.nextInt(20, 99); val d = random.nextInt(2, 9)
            MathProblem("$a × $b − $c × $d", a * b - c * d)
        }
    }
}
