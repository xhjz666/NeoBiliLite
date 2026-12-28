import SwiftUI

// ============================================================================
// v3.6.3 — 从 B 站关注列表里勾选导入
// ----------------------------------------------------------------------------
// 之前「导入 B 站关注列表」会把关注的人一次性全部订阅进来，
// 首页立刻变成娱乐版 B 站。这里改成：先拉列表 → 搜索/勾选 → 只导入勾中的。
// 已订阅的人默认不勾、不可重复导入。
// ============================================================================

struct FollowingsPickSheet: View {
    @ObservedObject var sub: SubscriptionModel
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    let candidates: [SubUp]

    @State private var keyword = ""
    @State private var picked: Set<String> = []
    @State private var importing = false
    @State private var message = ""

    private var subscribedIds: Set<String> { Set(sub.ups.map { $0.id }) }

    private var filtered: [SubUp] {
        let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !kw.isEmpty else { return candidates }
        return candidates.filter { $0.name.lowercased().contains(kw) }
    }

    private var importable: [SubUp] {
        filtered.filter { !subscribedIds.contains($0.id) }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                TextField("搜索关注的人", text: $keyword)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(C.card, in: Capsule(style: .continuous))
                    .overlay(Capsule(style: .continuous).strokeBorder(C.line, lineWidth: 0.8))
                    .padding(.horizontal, 16)
                    .padding(.top, 12)

                HStack(spacing: 10) {
                    Button {
                        picked = Set(importable.map { $0.id })
                    } label: {
                        Text("全选当前")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(C.brand)
                    }
                    .buttonStyle(.plain)

                    Button {
                        picked.removeAll()
                    } label: {
                        Text("清空")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(C.t2)
                    }
                    .buttonStyle(.plain)

                    Spacer()
                    Text("已选 \(picked.count) / 可导入 \(importable.count)")
                        .font(.system(size: 12))
                        .foregroundStyle(C.t3)
                }
                .padding(.horizontal, 18)
                .padding(.top, 10)

                if !message.isEmpty {
                    Text(message)
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                        .padding(.top, 6)
                }

                List {
                    ForEach(filtered) { up in
                        let already = subscribedIds.contains(up.id)
                        let on = picked.contains(up.id)
                        Button {
                            guard !already else { return }
                            if on { picked.remove(up.id) } else { picked.insert(up.id) }
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: already ? "checkmark.circle.fill" : (on ? "checkmark.circle.fill" : "circle"))
                                    .font(.system(size: 18))
                                    .foregroundStyle(already ? C.t3 : (on ? C.brand : C.t3))
                                AsyncImage(url: URL(string: fixURL(up.face))) { phase in
                                    if let img = phase.image {
                                        img.resizable().scaledToFill()
                                    } else {
                                        C.soft
                                    }
                                }
                                .frame(width: 34, height: 34)
                                .clipShape(Circle())

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(up.name)
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(already ? C.t3 : C.t1)
                                        .lineLimit(1)
                                    Text(already ? "已订阅" : (up.fans > 0 ? "\(formatCount(up.fans)) 粉丝" : " "))
                                        .font(.system(size: 11))
                                        .foregroundStyle(C.t3)
                                }
                                Spacer()
                            }
                            .padding(.vertical, 3)
                        }
                        .buttonStyle(.plain)
                        .disabled(already)
                    }
                }
                .listStyle(.plain)
            }
            .background(C.bg)
            .navigationTitle("选择要导入的 UP 主")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(importing ? "导入中…" : "导入 \(picked.count) 位") {
                        Task { await doImport() }
                    }
                    .disabled(importing || picked.isEmpty)
                }
            }
        }
    }

    private func doImport() async {
        importing = true
        message = ""
        var added = 0
        let now = Date().timeIntervalSince1970
        for up in candidates where picked.contains(up.id) && !subscribedIds.contains(up.id) {
            var u = up
            u.addedAt = now
            sub.ups.append(u)
            added += 1
        }
        sub.persist()
        sub.msg = "已导入 \(added) 位 UP 主"
        await sub.checkUpdates()
        importing = false
        dismiss()
    }
}
