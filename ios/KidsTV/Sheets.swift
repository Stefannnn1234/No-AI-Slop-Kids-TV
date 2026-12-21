import SwiftUI

/// Parents-only multiplication question before anything that changes the show list.
struct Gate {
    var action: (() -> Void)?
    var a = 0
    var b = 0
    var text = ""
    var show = false

    mutating func ask(_ run: @escaping () -> Void) {
        action = run
        a = Int.random(in: 6...9)
        b = Int.random(in: 6...9)
        text = ""
        show = true
    }
}

extension View {
    func parentGate(_ gate: Binding<Gate>) -> some View {
        alert("Parents only", isPresented: gate.show) {
            TextField("Answer", text: gate.text).keyboardType(.numberPad)
            Button("OK") {
                if Int(gate.wrappedValue.text.trimmingCharacters(in: .whitespaces)) == gate.wrappedValue.a * gate.wrappedValue.b {
                    gate.wrappedValue.action?()
                }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("What is \(gate.wrappedValue.a) × \(gate.wrappedValue.b)?")
        }
    }
}

struct AddShowSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var link = ""
    @State private var language = "both"
    @State private var error = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("Show") {
                    TextField("Name (optional)", text: $name)
                    TextField("YouTube playlist or channel link", text: $link)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                }
                Section("Language") {
                    Picker("Language", selection: $language) {
                        Text("Both").tag("both"); Text("Srpski").tag("sr"); Text("English").tag("en")
                    }.pickerStyle(.segmented)
                }
                if !error.isEmpty { Text(error).foregroundStyle(.red) }
            }
            .navigationTitle("Add a show")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add") {
                        guard let src = ShowParser.source(from: link) else {
                            error = "Couldn't use that link. Use a YouTube playlist or channel link."
                            return
                        }
                        store.addCustom(name: name.isEmpty ? "My show" : name, list: src, language: language)
                        dismiss()
                    }
                }
            }
        }
    }
}

struct OnlineListSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    @State private var url = ""
    let onResult: (String) -> Void

    var body: some View {
        NavigationStack {
            Form {
                Section("Link to your shows list (.json)") {
                    TextField("https://...", text: $url).textInputAutocapitalization(.never).autocorrectionDisabled()
                }
                Section { Text("The app re-downloads this list every time it opens, so you can change it from anywhere.")
                    .font(.footnote).foregroundStyle(.secondary) }
            }
            .navigationTitle("Online list")
            .onAppear { url = store.remoteURL }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save and sync") {
                        let u = url.trimmingCharacters(in: .whitespaces)
                        dismiss()
                        Task { onResult(await store.setRemote(u)) }
                    }
                }
            }
        }
    }
}
