grammar Psy;
file: inclusion* component+ 'experiment' identifier ('for' root=identifier)? '{'
      ('seed' seedValue=NUM ';')? ('repeat' repetitions=NUM ';')? change* 'run' duration 'step' duration ';' '}' EOF;
inclusion: 'import' qualified ';';
qualified: identifier ('.' (identifier | 'memory'))+;
library: inclusion* component EOF;
component: ('module'|'agent') identifier '{' (decl | instance)+ ('continuous' '{' equation+ '}')? connection* trigger* handler* fading* '}';
fading: 'decay' path 'half_life' duration ';';
instance: type=identifier name=identifier (';' | '{' setting+ '}' ';'?);
setting: identifier '=' (value | distribution) ';';
path: identifier ('.' identifier)*;
connection: source=path arrow=('->'|'-|') target=path ('weight' (value | parameter=path))? ';';
trigger: ('when' path 'crosses' direction=('above'|'below') value | 'after' duration)
         '{' ('emit' eventName=identifier ';' | 'choose' '{' branch+ '}') '}';
branch: NUM '%' ':' 'emit' identifier ';';
handler: 'on' path '{' action+ '}';
action: path '+=' expr ';';
decl: (kind=('state'|'memory') identifier '=' value
     | kind='parameter' identifier '=' (value | distribution)
     | kind='input' 'signal' identifier) ';';
distribution: 'normal' '(' value ',' value ')';
value: '-'? NUM;
equation: 'd' '(' identifier ')' '/' 'dt' '=' expr ';';
expr: '-' expr
    | '(' expr ')'
    | NUM
    | path
    | expr op=('*'|'/') expr
    | expr op=('+'|'-') expr;
change: 'at' duration path '=' value ';';
duration: NUM unit=('s'|'ms');
identifier: ID | 'decay' | 'agent' | 'import';
ID: [a-zA-Z_][a-zA-Z_0-9]*;
NUM: [0-9]+ ('.' [0-9]+)?;
COMMENT: '//' ~[\r\n]* -> skip;
WS: [ \t\r\n]+ -> skip;
