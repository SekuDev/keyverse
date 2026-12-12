import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() => runApp(const Keyverse());
class Keyverse extends StatelessWidget {
  const Keyverse({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'KEYVERSE', debugShowCheckedModeBanner: false,
    theme: ThemeData(colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xff8aa4ff), brightness: Brightness.dark), useMaterial3: true),
    home: const Studio());
}
class Studio extends StatefulWidget {
  const Studio({super.key});
  @override
  State<Studio> createState() => _StudioState();
}
class _StudioState extends State<Studio> {
  static const channel = MethodChannel('keyverse/settings');
  String theme = 'Midnight';
  bool sound = false, haptics = true;
  String status = '';
  @override
  void initState() { super.initState(); load(); }
  Future<void> load() async {
    try {
      final data = await channel.invokeMapMethod<String, dynamic>('read');
      if (!mounted || data == null) return;
      setState(() { theme = data['theme'] as String; sound = data['sound'] as bool; haptics = data['haptics'] as bool; });
    } on PlatformException catch (e) { if (mounted) setState(() => status = e.message ?? 'Settings unavailable'); }
  }
  Future<void> action(String method, [Object? args]) async {
    try {
      await channel.invokeMethod<void>(method, args);
      if (method == 'save' && mounted) setState(() => status = 'Saved. Reopen the keyboard to apply.');
    } on PlatformException catch (e) { if (mounted) setState(() => status = e.message ?? 'Action unavailable'); }
  }
  void save() => action('save', {'theme':theme, 'sound':sound, 'haptics':haptics});
  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('KEYVERSE')),
    body: SafeArea(child: ListView(padding: const EdgeInsets.all(20), children: [
      Text('Your keys. Your feel.', style: Theme.of(context).textTheme.headlineMedium),
      const SizedBox(height: 8), const Text('Typing responsiveness preview • 0.2'),
      const SizedBox(height: 24),
      FilledButton(onPressed: () => action('enable'), child: const Text('1. Enable KEYVERSE')),
      OutlinedButton(onPressed: () => action('select'), child: const Text('2. Select KEYVERSE')),
      const SizedBox(height: 24),
      const Text('Appearance', style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold)),
      Wrap(spacing: 8, children: ['Midnight','Ivory','Spectrum'].map((name) => ChoiceChip(label: Text(name), selected: theme == name, onSelected: (_) {setState(() => theme = name); save();})).toList()),
      const SizedBox(height: 16),
      SwitchListTile(title: const Text('Mechanical sound'), subtitle: const Text('Experimental synthesized click'), value: sound, onChanged: (v) {setState(() => sound = v); save();}),
      SwitchListTile(title: const Text('Keypress vibration'), value: haptics, onChanged: (v) {setState(() => haptics = v); save();}),
      const SizedBox(height: 24),
      const TextField(decoration: InputDecoration(border: OutlineInputBorder(), labelText: 'Test your keyboard here'), maxLines: 3),
      const SizedBox(height: 12), Text(status),
      const Text('Offline prototype. No message history, network permission or analytics. Predictions and advanced typing are not implemented yet.'),
    ])));
}
