import SwiftUI
import UIKit

struct PomodoroView: View {
    @Environment(\.palette) private var C
    @AppStorage("pomodoro_focus_min") private var focusMin: Int = 25
    @AppStorage("pomodoro_break_min") private var breakMin: Int = 5
    @AppStorage("pomodoro_done_count") private var doneCount: Int = 0

    @State private var mode = 0
    @State private var remaining: Int = 25 * 60
    @State private var running = false
    @State private var endDate: Date?

    private var totalSeconds: Int {
        max(1, (mode == 0 ? focusMin : breakMin) * 60)
    }

    private var progress: Double {
        let p = 1.0 - Double(remaining) / Double(totalSeconds)
        return min(1.0, max(0.0, p))
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("番茄钟")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(C.t1)
                    Text("专注 25 分钟，休息 5 分钟")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 6)

                Picker("模式", selection: $mode) {
                    Text("专注").tag(0)
                    Text("休息").tag(1)
                }
                .pickerStyle(.segmented)
                .onChange(of: mode) { m in
                    stopTimer()
                    remaining = (m == 0 ? focusMin : breakMin) * 60
                }

                ZStack {
                    Circle()
                        .stroke(C.line.opacity(0.7), lineWidth: 14)
                    Circle()
                        .trim(from: 0, to: progress)
                        .stroke(C.brand, style: StrokeStyle(lineWidth: 14, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .animation(.linear(duration: 0.4), value: progress)
                    VStack(spacing: 6) {
                        Text(timeText)
                            .font(.system(size: 52, weight: .bold, design: .rounded))
                            .monospacedDigit()
                            .foregroundStyle(C.t1)
                        Text(mode == 0 ? "专注中" : "休息一下")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                    }
                }
                .frame(width: 250, height: 250)
                .padding(.vertical, 10)

                HStack(spacing: 12) {
                    Button {
                        if running {
                            pauseTimer()
                        } else {
                            startTimer()
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: running ? "pause.fill" : "play.fill")
                            Text(running ? "暂停" : "开始")
                        }
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(C.onBrand)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(C.brand, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button {
                        stopTimer()
                        remaining = totalSeconds
                    } label: {
                        Text("重置")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(C.t1)
                            .frame(width: 96)
                            .padding(.vertical, 14)
                            .background(C.soft, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }

                GlassCard(padding: 14) {
                    VStack(spacing: 12) {
                        HStack {
                            Label("今日完成", systemImage: "flame.fill")
                                .font(.system(size: 13, weight: .medium))
                                .foregroundStyle(C.t1)
                            Spacer()
                            Text("\(doneCount) 个番茄")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(C.brand)
                        }
                        Stepper("专注时长：\(focusMin) 分钟", value: $focusMin, in: 5...90, step: 5)
                            .font(.system(size: 13))
                            .foregroundStyle(C.t1)
                            .disabled(running)
                            .onChange(of: focusMin) { _ in
                                if !running && mode == 0 { remaining = totalSeconds }
                            }
                        Stepper("休息时长：\(breakMin) 分钟", value: $breakMin, in: 1...30, step: 1)
                            .font(.system(size: 13))
                            .foregroundStyle(C.t1)
                            .disabled(running)
                            .onChange(of: breakMin) { _ in
                                if !running && mode == 1 { remaining = totalSeconds }
                            }
                    }
                }
                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 16)
        }
        .task(id: running) {
            guard running else { return }
            while !Task.isCancelled && running {
                if let end = endDate {
                    let left = Int(end.timeIntervalSinceNow.rounded())
                    remaining = max(0, left)
                    if left <= 0 {
                        finish()
                        break
                    }
                }
                try? await Task.sleep(nanoseconds: 400_000_000)
            }
        }
    }

    private var timeText: String {
        let s = max(0, remaining)
        return String(format: "%02d:%02d", s / 60, s % 60)
    }

    private func startTimer() {
        if remaining <= 0 { remaining = totalSeconds }
        endDate = Date().addingTimeInterval(Double(remaining))
        running = true
    }

    private func pauseTimer() {
        if let end = endDate {
            remaining = max(0, Int(end.timeIntervalSinceNow.rounded()))
        }
        running = false
        endDate = nil
    }

    private func stopTimer() {
        running = false
        endDate = nil
    }

    private func finish() {
        running = false
        endDate = nil
        let feedback = UINotificationFeedbackGenerator()
        feedback.notificationOccurred(.success)
        if mode == 0 {
            doneCount += 1
            mode = 1
            remaining = breakMin * 60
        } else {
            mode = 0
            remaining = focusMin * 60
        }
    }
}
