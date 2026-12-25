package com.example.gba

/**
 * Physical Game Boy Advance buttons mapped to their hardware bit positions
 * in the KEYINPUT register (0x04000130, active-low: 0 = pressed, 1 = released).
 */
enum class GbaButton(val bit: Int, val label: String) {
  A(0, "A"),
  B(1, "B"),
  SELECT(2, "SELECT"),
  START(3, "START"),
  RIGHT(4, "RIGHT"),
  LEFT(5, "LEFT"),
  UP(6, "UP"),
  DOWN(7, "DOWN"),
  R(8, "R"),
  L(9, "L");

  val mask: Int = 1 shl bit
}
