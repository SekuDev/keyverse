import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() => runApp(const Keyverse());

const palettes = <String,List<Color>>{
  'Midnight':[Color(0xff10131c),Color(0xff292f40),Color(0xfff4f5ff),Color(0xff414b68)],
  'Ivory':[Color(0xffd8d2c5),Color(0xfff7f2e7),Color(0xff302a23),Color(0xffc7b49c)],
  'Spectrum':[Color(0xff10131c),Color(0xff292f40),Color(0xfff4f5ff),Color(0xff286b82)],
  'OLED':[Colors.black,Color(0xff141414),Colors.white,Color(0xff303030)],
  'Sakura':[Color(0xfff6dde8),Color(0xfffff2f8),Color(0xff502b40),Color(0xffe9b4cc)],
  'Forest':[Color(0xff101e19),Color(0xff263c32),Color(0xffe1f5e8),Color(0xff396a50)],
  'Glacier':[Color(0xff142331),Color(0xff2c4357),Color(0xfff1faff),Color(0xff467694)],
  'Amber':[Color(0xff251c15),Color(0xff403124),Color(0xfffff0d9),Color(0xff8b5730)],
};

class Keyverse extends StatelessWidget {
  const Keyverse({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title:'KEYVERSE', debugShowCheckedModeBanner:false,
    theme:ThemeData(colorScheme:ColorScheme.fromSeed(seedColor:const Color(0xff94aaff),brightness:Brightness.dark),scaffoldBackgroundColor:const Color(0xff10131b),useMaterial3:true),
    home:const Studio());
}
class Studio extends StatefulWidget {
  const Studio({super.key});
  @override
  State<Studio> createState()=>_StudioState();
}
class _StudioState extends State<Studio> {
  static const channel=MethodChannel('keyverse/settings');
  final controller=TextEditingController();
  String theme='Midnight', profile='Thock', status='';
  bool sound=false,haptics=true,numbers=true,depth=true,loaded=false;
  int volume=65,strength=45,height=49,gap=2,radius=8,tab=0;
  @override
  void initState(){super.initState();load();}
  @override
  void dispose(){controller.dispose();super.dispose();}
  Future<void> load() async {
    try{
      final data=await channel.invokeMapMethod<String,dynamic>('read');
      if(!mounted || data==null)return;
      setState((){
        theme=palettes.containsKey(data['theme'])?data['theme'] as String:'Midnight';
        profile=data['profile'] as String? ?? 'Thock';
        sound=data['sound'] as bool? ?? false;haptics=data['haptics'] as bool? ?? true;
        numbers=data['numbers'] as bool? ?? true;depth=data['depth'] as bool? ?? true;
        volume=data['volume'] as int? ?? 65;strength=data['strength'] as int? ?? 45;
        height=data['height'] as int? ?? 49;gap=data['gap'] as int? ?? 2;radius=data['radius'] as int? ?? 8;
        loaded=true;
      });
    }on PlatformException catch(e){if(mounted)setState(()=>status=e.message??'Could not load settings');}
  }
  Future<void> action(String method,[Object? args]) async{
    try{await channel.invokeMethod<void>(method,args);
      if(method=='save'&&mounted)setState(()=>status='Saved locally. Reopen the keyboard to apply.');
    }on PlatformException catch(e){if(mounted)setState(()=>status=e.message??'Action unavailable');}
  }
  void save()=>action('save',{'theme':theme,'profile':profile,'sound':sound,'haptics':haptics,'numbers':numbers,'depth':depth,'volume':volume,'strength':strength,'height':height,'gap':gap,'radius':radius});
  void change(VoidCallback fn){setState(fn);save();}
  Widget heading(String title,String subtitle)=>Padding(padding:const EdgeInsets.only(bottom:16),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Text(title,style:Theme.of(context).textTheme.headlineMedium),const SizedBox(height:5),Text(subtitle,style:Theme.of(context).textTheme.bodyMedium)]));
  Widget section(String title,List<Widget> children)=>Card(child:Padding(padding:const EdgeInsets.all(14),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Text(title,style:Theme.of(context).textTheme.titleMedium),const SizedBox(height:8),...children])));
  Widget slider(String title,int value,int min,int max,ValueChanged<int> update)=>Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Row(mainAxisAlignment:MainAxisAlignment.spaceBetween,children:[Text(title),Text('$value')]),Slider(value:value.clamp(min,max).toDouble(),min:min.toDouble(),max:max.toDouble(),divisions:max-min,onChanged:(v)=>setState(()=>update(v.round())),onChangeEnd:(_)=>save())]);
  Widget preview(){
    final p=palettes[theme]!;
    final rows=[if(numbers)'1234567890','qwertyuiop','asdfghjkl','zxcvbnm',' ,    . '];
    return AnimatedContainer(duration:const Duration(milliseconds:180),padding:const EdgeInsets.all(8),decoration:BoxDecoration(color:p[0],borderRadius:BorderRadius.circular(14)),child:Column(children:rows.map((row)=>Row(mainAxisAlignment:MainAxisAlignment.center,children:row.split('').map((key)=>Expanded(child:AnimatedContainer(duration:const Duration(milliseconds:150),height:height*.65,margin:EdgeInsets.all(gap.toDouble()/1.5),alignment:Alignment.center,decoration:BoxDecoration(color:p[1],borderRadius:BorderRadius.circular(radius*.65),boxShadow:depth?[BoxShadow(color:p[3],offset:const Offset(0,2))]:[]),child:Text(key,style:TextStyle(color:p[2]))))).toList())).toList()));
  }
  List<Widget> home()=>[
    heading('Your keys. Your feel.','KEYVERSE 0.3 • Studio preview'),
    section('Get started',[FilledButton(onPressed:()=>action('enable'),child:const Text('1. Enable KEYVERSE')),OutlinedButton(onPressed:()=>action('select'),child:const Text('2. Select KEYVERSE'))]),
    const SizedBox(height:12),preview(),const SizedBox(height:12),
    section('Typing lab',[TextField(controller:controller,maxLines:4,decoration:const InputDecoration(labelText:'Type here to test the actual keyboard',border:OutlineInputBorder())),TextButton(onPressed:controller.clear,child:const Text('Clear test text'))]),
    const SizedBox(height:8),const Text('Offline-first. Test with ordinary text only. No typed-message history or internet permission in release builds.'),
  ];
  List<Widget> design()=>[
    heading('Design studio','Make every key your own.'),preview(),const SizedBox(height:12),
    section('Theme collection',[Wrap(spacing:8,runSpacing:6,children:palettes.keys.map((name)=>ChoiceChip(label:Text(name),avatar:CircleAvatar(backgroundColor:palettes[name]![3]),selected:theme==name,onSelected:(_)=>change(()=>theme=name))).toList())]),
    section('Key geometry',[slider('Key height (dp)',height,40,60,(v)=>height=v),slider('Key spacing (dp)',gap,0,4,(v)=>gap=v),slider('Corner radius (dp)',radius,0,18,(v)=>radius=v),SwitchListTile(contentPadding:EdgeInsets.zero,title:const Text('Mechanical depth'),value:depth,onChanged:(v)=>change(()=>depth=v)),SwitchListTile(contentPadding:EdgeInsets.zero,title:const Text('Number row'),value:numbers,onChanged:(v)=>change(()=>numbers=v))]),
  ];
  List<Widget> feel()=>[
    heading('Switch studio','Tune the sound and tactile response.'),
    section('Acoustics',[SwitchListTile(contentPadding:EdgeInsets.zero,title:const Text('Typing sounds'),value:sound,onChanged:(v)=>change(()=>sound=v)),Wrap(spacing:8,children:['Thock','Cream','Clack','Click'].map((name)=>ChoiceChip(label:Text(name),selected:profile==name,onSelected:(_)=>change(()=>profile=name))).toList()),slider('Volume (%)',volume,0,100,(v)=>volume=v),const Text('Original synthesized samples. Space, delete and enter have distinct pitches.')]),
    section('Haptics',[SwitchListTile(contentPadding:EdgeInsets.zero,title:const Text('Keypress vibration'),value:haptics,onChanged:(v)=>change(()=>haptics=v)),slider('Strength (%)',strength,0,100,(v)=>strength=v),const Text('Strength adjustment depends on your phone’s vibration motor. System haptic preferences are respected.')]),
    section('Test your switch',[TextField(controller:controller,maxLines:2,decoration:const InputDecoration(labelText:'Try your settings',border:OutlineInputBorder()))]),
  ];
  List<Widget> settings()=>[
    heading('Settings','Control your keyboard experience.'),
    section('Keyboard',[ListTile(title:const Text('Enable keyboard'),onTap:()=>action('enable')),ListTile(title:const Text('Switch input method'),onTap:()=>action('select'))]),
    section('Privacy',[const Text('No analytics, message logging or clipboard history. Paste is only triggered by tapping Paste, and is unavailable in protected fields. Sound is disabled in protected fields.')]),
    section('Reset',[OutlinedButton(onPressed:()=>change((){theme='Midnight';profile='Thock';sound=false;haptics=true;numbers=true;depth=true;volume=65;strength=45;height=49;gap=2;radius=8;}),child:const Text('Restore defaults'))]),
    section('About',[const Text('KEYVERSE 0.3 • Development preview'),const Text('Autocorrect, full dictionaries, glide typing and advanced Gboard equivalents are not implemented yet.')]),
  ];
  @override
  Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:const Text('KEYVERSE',style:TextStyle(letterSpacing:3,fontWeight:FontWeight.bold))),
    body:SafeArea(child:!loaded?Center(child:Text(status.isEmpty?'Loading settings…':status)):ListView(key:ValueKey(tab),padding:const EdgeInsets.all(16),children:[...switch(tab){1=>design(),2=>feel(),3=>settings(),_=>home()},if(status.isNotEmpty)Padding(padding:const EdgeInsets.all(8),child:Text(status))])),
    bottomNavigationBar:NavigationBar(selectedIndex:tab,onDestinationSelected:(v){FocusScope.of(context).unfocus();setState(()=>tab=v);},destinations:const [NavigationDestination(icon:Icon(Icons.keyboard),label:'Home'),NavigationDestination(icon:Icon(Icons.palette_outlined),label:'Design'),NavigationDestination(icon:Icon(Icons.graphic_eq),label:'Feel'),NavigationDestination(icon:Icon(Icons.settings_outlined),label:'Settings')]));
}
