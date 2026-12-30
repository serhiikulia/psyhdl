grammar Psy;
file: component+ 'experiment' identifier ('for' root=identifier)? '{' change* 'run' duration 'step' duration ';' '}' EOF;
component: 'module' identifier '{' (decl | instance)+ ('continuous' '{' equation+ '}')? connection* trigger* handler* fading* '}';
fading: 'decay' path 'half_life' duration ';';
instance: type=identifier name=identifier ';';
path: identifier ('.' identifier)*;
connection: source=path arrow=('->'|'-|') target=path ('weight' (value | parameter=path))? ';';
trigger: ('when' path 'crosses' direction=('above'|'below') value | 'after' duration)
         '{' 'emit' eventName=identifier ';' '}';
handler: 'on' path '{' action+ '}';
action: path '+=' expr ';';
decl: (kind=('state'|'parameter'|'memory') identifier '=' value | kind='input' 'signal' identifier) ';';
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
identifier: ID | 'decay';
ID: [a-zA-Z_][a-zA-Z_0-9]*;
NUM: [0-9]+ ('.' [0-9]+)?;
COMMENT: '//' ~[\r\n]* -> skip;
WS: [ \t\r\n]+ -> skip;
